package com.pos.backend.config;

public final class ShopContext {

    public static final Long DEFAULT_SHOP_ID = 1L;
    private static final ThreadLocal<Long> CURRENT_SHOP_ID = new ThreadLocal<>();

    private ShopContext() {}

    public static void setShopId(Long shopId) {
        CURRENT_SHOP_ID.set(shopId != null ? shopId : DEFAULT_SHOP_ID);
    }

    public static Long getShopId() {
        Long id = CURRENT_SHOP_ID.get();
        return id != null ? id : DEFAULT_SHOP_ID;
    }

    public static void clear() {
        CURRENT_SHOP_ID.remove();
    }
}
