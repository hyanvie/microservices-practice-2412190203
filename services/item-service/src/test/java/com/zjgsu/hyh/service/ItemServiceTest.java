package com.zjgsu.hyh.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ItemServiceTest {

    @Test
    void onlyReservationOwnerCanReleaseStock() {
        ItemService service = new ItemService();
        service.reserveForOrder("item-1001", "order-a");
        assertThrows(ItemService.ItemUnavailableException.class,
                () -> service.reserveForOrder("item-1001", "order-b"));
        service.releaseForOrder("item-1001", "order-b");
        assertFalse(service.getItem("item-1001").onSale());
        service.releaseForOrder("item-1001", "order-a");
        assertTrue(service.getItem("item-1001").onSale());
        service.reserveForOrder("item-1001", "order-b");
        service.releaseForOrder("item-1001", "order-a");
        assertFalse(service.getItem("item-1001").onSale());
    }

    @Test
    void reserveMarksItemUnavailable() {
        ItemService service = new ItemService();

        service.reserve("item-1001");

        assertFalse(service.getItem("item-1001").onSale());
        assertThrows(ItemService.ItemUnavailableException.class, () -> service.reserve("item-1001"));
    }
}
