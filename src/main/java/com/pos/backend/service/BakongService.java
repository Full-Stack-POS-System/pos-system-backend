package com.pos.backend.service;

import com.pos.backend.config.BakongProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Slf4j
@Service
public class BakongService {

    private final RestClient restClient;
    private final BakongProperties props;

    public BakongService(BakongProperties props) {
        this.props = props;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder()
            .requestFactory(factory)
            .baseUrl(props.baseUrl())
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.token())
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .defaultHeader(HttpHeaders.USER_AGENT, "ModernPOS/1.0")
            .build();
    }

    public KhqrData generateKhqr(String orderNumber, BigDecimal amountUsd) {
        return generateKhqr(orderNumber, amountUsd, "USD", amountUsd);
    }

    public KhqrData generateKhqr(String orderNumber, BigDecimal amountUsd, String currency, BigDecimal khqrAmount) {
        boolean isKhr = "KHR".equalsIgnoreCase(currency);
        String currencyCode = isKhr ? "116" : "840";
        BigDecimal effectiveAmount = (khqrAmount != null ? khqrAmount : amountUsd);
        String formattedAmount = isKhr
            ? effectiveAmount.setScale(0, RoundingMode.HALF_UP).toPlainString()
            : effectiveAmount.setScale(2, RoundingMode.HALF_UP).toPlainString();

        // EMVCo / KHQR TLV payload builder (tag 00 = Payload Format, 29 = Merchant Account Info, 53 = Currency 840 USD / 116 KHR, 54 = Amount, 58 = KH, 59 = Merchant Name, 60 = City, 62 = Bill Number)
        String merchantAccount = tlv("00", props.accountId());
        String merchantInfo = tlv("29", merchantAccount);
        String additionalData = tlv("01", orderNumber);
        long nowMs = System.currentTimeMillis();
        long expiresAtMs = nowMs + 15 * 60 * 1000L; // 15 minutes validity
        String timestampTag = tlv("99", tlv("00", String.valueOf(nowMs)) + tlv("01", String.valueOf(expiresAtMs)));

        String withoutCrc =
            tlv("00", "01") +
            tlv("01", "12") + // Dynamic QR
            merchantInfo +
            tlv("52", "5999") +
            tlv("53", currencyCode) + // 840 = USD, 116 = KHR
            tlv("54", formattedAmount) +
            tlv("58", "KH") +
            tlv("59", truncate(props.merchantName(), 25)) +
            tlv("60", truncate(props.merchantCity(), 15)) +
            tlv("62", additionalData) +
            timestampTag +
            "6304";

        String crc = calculateCrc16Ccitt(withoutCrc);
        String qrPayload = withoutCrc + crc;
        String md5 = md5Hex(qrPayload);

        return new KhqrData(qrPayload, md5);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> checkTransactionByMd5(String md5Hash) {
        try {
            Map<String, Object> res = restClient.post()
                .uri("/v1/check_transaction_by_md5")
                .body(Map.of("md5", md5Hash))
                .retrieve()
                .body(Map.class);
            return res != null ? res : Map.of("responseCode", 1, "responseMessage", "Empty Bakong response");
        } catch (Exception ex) {
            log.warn("Bakong check_transaction_by_md5 failed for md5 {}: {}", md5Hash, ex.getMessage());
            return Map.of(
                "responseCode", 1,
                "responseMessage", ex.getMessage() != null ? ex.getMessage() : "Bakong API unreachable"
            );
        }
    }

    private String tlv(String tag, String value) {
        String len = String.format("%02d", value.length());
        return tag + len + value;
    }

    private String truncate(String val, int max) {
        if (val == null) return "";
        return val.length() <= max ? val : val.substring(0, max);
    }

    private String md5Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm unavailable", e);
        }
    }

    private String calculateCrc16Ccitt(String data) {
        int crc = 0xFFFF;
        for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = (crc << 1) ^ 0x1021;
                } else {
                    crc <<= 1;
                }
            }
        }
        return String.format("%04X", crc & 0xFFFF);
    }

    public record KhqrData(String qrPayload, String md5) {}
}
