package com.pos.backend.service.calculator;

import jakarta.annotation.PostConstruct;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Slf4j
@Service
public class NbcExchangeRateService {

    private static final String NBC_RATE_URL =
        "https://www.nbc.gov.kh/english/economic_research/exchange_rate.php";
    private static final ZoneId KH_ZONE = ZoneId.of("Asia/Phnom_Penh");

    private static final BigDecimal DEFAULT_BUY_RATE = new BigDecimal("4050");
    private static final BigDecimal DEFAULT_SELL_RATE = new BigDecimal("4080");
    private static final BigDecimal DEFAULT_OFFICIAL_RATE = new BigDecimal("4065");

    private final RestClient restClient;
    private final AtomicReference<NbcRateSnapshot> currentRate = new AtomicReference<>(
        new NbcRateSnapshot(
            DEFAULT_BUY_RATE,
            DEFAULT_SELL_RATE,
            DEFAULT_OFFICIAL_RATE,
            LocalDate.now(KH_ZONE),
            LocalDateTime.now(KH_ZONE),
            "NBC_DEFAULT"
        )
    );

    public NbcExchangeRateService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @PostConstruct
    public void init() {
        refreshDailyRate();
    }

    /**
     * Daily schedule at 08:00 AM Cambodia time (Asia/Phnom_Penh) to sync NBC Buy/Sell/Official USD-KHR rates.
     */
    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Phnom_Penh")
    public void scheduledDailyRefresh() {
        log.info("Running scheduled daily NBC exchange rate refresh...");
        refreshDailyRate();
    }

    public NbcRateSnapshot refreshDailyRate() {
        try {
            String html = restClient.get()
                .uri(NBC_RATE_URL)
                .header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                .header(HttpHeaders.ACCEPT, "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .retrieve()
                .body(String.class);

            if (html != null && !html.isBlank()) {
                NbcRateSnapshot parsed = parseNbcHtml(html);
                if (parsed != null) {
                    currentRate.set(parsed);
                    log.info(
                        "Updated NBC USD/KHR rates -> Buy: {}, Sell: {}, Official: {} ({})",
                        parsed.buyRate(), parsed.sellRate(), parsed.officialRate(), parsed.rateDate()
                    );
                    return parsed;
                }
            }
        } catch (Exception ex) {
            log.warn("Could not fetch live NBC exchange rate ({}); keeping current rate.", ex.getMessage());
        }
        return currentRate.get();
    }

    public NbcRateSnapshot getCurrentRate() {
        return currentRate.get();
    }

    /**
     * Converts an amount between USD and KHR using NBC Buy/Sell/Official rates.
     * - USD -> KHR defaults to SELL rate (Ask) and rounds to nearest 100 KHR for Bakong KHQR.
     * - KHR -> USD defaults to BUY rate (Bid).
     */
    public CalculationResult calculate(BigDecimal amount, String fromCurrency, String toCurrency, String rateType) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Amount must be >= 0");
        }
        String from = normalizeCurrency(fromCurrency, "USD");
        String to = normalizeCurrency(toCurrency, "USD".equals(from) ? "KHR" : "USD");
        NbcRateSnapshot snapshot = currentRate.get();

        String effectiveRateType = (rateType == null || rateType.isBlank())
            ? ("USD".equals(from) ? "SELL" : "BUY")
            : rateType.trim().toUpperCase();

        BigDecimal rateUsed = switch (effectiveRateType) {
            case "BUY" -> snapshot.buyRate();
            case "OFFICIAL" -> snapshot.officialRate();
            default -> snapshot.sellRate();
        };

        BigDecimal converted;
        if (from.equals(to)) {
            converted = "KHR".equals(to)
                ? roundToNearest100Khr(amount)
                : amount.setScale(2, RoundingMode.HALF_UP);
        } else if ("USD".equals(from) && "KHR".equals(to)) {
            converted = roundToNearest100Khr(amount.multiply(rateUsed));
        } else {
            converted = amount.divide(rateUsed, 2, RoundingMode.HALF_UP);
        }

        return new CalculationResult(
            from,
            to,
            amount,
            converted,
            rateUsed,
            effectiveRateType,
            snapshot.buyRate(),
            snapshot.sellRate(),
            snapshot.officialRate(),
            snapshot.rateDate(),
            snapshot.lastUpdated()
        );
    }

    /**
     * Auto-calculates KHR amount for Bakong KHQR payment from USD total using NBC daily Sell rate.
     */
    public BigDecimal calculateKhrForBakong(BigDecimal amountUsd) {
        if (amountUsd == null) {
            return BigDecimal.ZERO;
        }
        return calculate(amountUsd, "USD", "KHR", "SELL").convertedAmount();
    }

    private BigDecimal roundToNearest100Khr(BigDecimal khr) {
        BigDecimal hundred = new BigDecimal("100");
        return khr.divide(hundred, 0, RoundingMode.HALF_UP).multiply(hundred);
    }

    private String normalizeCurrency(String c, String fallback) {
        if (c == null || c.isBlank()) return fallback;
        String upper = c.trim().toUpperCase();
        return "KHR".equals(upper) ? "KHR" : "USD";
    }

    private NbcRateSnapshot parseNbcHtml(String html) {
        // Parse Official Exchange Rate from NBC page (e.g. "Official Exchange Rate : 4,065" or USD/KHR row)
        BigDecimal official = extractRate(html, "Official\\s+Exchange\\s+Rate[^0-9]*([0-9,]+(?:\\.[0-9]+)?)");
        BigDecimal buy = extractRate(html, "USD/KHR[^0-9]*([0-9,]+(?:\\.[0-9]+)?)\\s*</td>\\s*<td[^>]*>\\s*([0-9,]+(?:\\.[0-9]+)?)", 1);
        BigDecimal sell = extractRate(html, "USD/KHR[^0-9]*([0-9,]+(?:\\.[0-9]+)?)\\s*</td>\\s*<td[^>]*>\\s*([0-9,]+(?:\\.[0-9]+)?)", 2);

        if (official == null && buy == null && sell == null) {
            return null;
        }
        BigDecimal resolvedOfficial = official != null
            ? official
            : (buy != null && sell != null
                ? buy.add(sell).divide(BigDecimal.valueOf(2), 0, RoundingMode.HALF_UP)
                : DEFAULT_OFFICIAL_RATE);
        BigDecimal resolvedBuy = buy != null ? buy : resolvedOfficial.subtract(new BigDecimal("15"));
        BigDecimal resolvedSell = sell != null ? sell : resolvedOfficial.add(new BigDecimal("15"));

        return new NbcRateSnapshot(
            resolvedBuy,
            resolvedSell,
            resolvedOfficial,
            LocalDate.now(KH_ZONE),
            LocalDateTime.now(KH_ZONE),
            "NBC_LIVE"
        );
    }

    private BigDecimal extractRate(String html, String regex) {
        return extractRate(html, regex, 1);
    }

    private BigDecimal extractRate(String html, String regex, int group) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        if (m.find() && m.groupCount() >= group) {
            try {
                String num = m.group(group).replace(",", "").trim();
                BigDecimal val = new BigDecimal(num);
                if (val.compareTo(new BigDecimal("3000")) > 0 && val.compareTo(new BigDecimal("6000")) < 0) {
                    return val;
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public record NbcRateSnapshot(
        BigDecimal buyRate,
        BigDecimal sellRate,
        BigDecimal officialRate,
        LocalDate rateDate,
        LocalDateTime lastUpdated,
        String source
    ) {}

    public record CalculationResult(
        String fromCurrency,
        String toCurrency,
        BigDecimal inputAmount,
        BigDecimal convertedAmount,
        BigDecimal rateUsed,
        String rateType,
        BigDecimal buyRate,
        BigDecimal sellRate,
        BigDecimal officialRate,
        LocalDate rateDate,
        LocalDateTime lastUpdated
    ) {}
}
