package com.zjgsu.hyh.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.zjgsu.hyh.client.ItemClient;
import com.zjgsu.hyh.client.ItemView;
import feign.FeignException;
import feign.Request;
import feign.Response;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class OrderServiceTest {

    @Test
    void reservationConflictDoesNotPersistOrder() {
        ItemClient client = mock(ItemClient.class);
        JdbcTemplate database = mock(JdbcTemplate.class);
        when(client.getItem("item-1001")).thenReturn(
                new ItemView("item-1001", "教材", new BigDecimal("35.00"), "seller-1001", true));
        when(client.reserve(anyString(), anyString())).thenThrow(feignException(409));
        OrderService service = new OrderService(client, database);
        assertThrows(OrderService.InvalidOrderException.class,
                () -> service.createOrder("item-1001", "buyer-1001"));
        verifyNoInteractions(database);
    }

    @Test
    void cancellationCanRetryFailedStockRelease() {
        ItemClient client = mock(ItemClient.class);
        when(client.getItem("item-1001")).thenReturn(
                new ItemView("item-1001", "教材", new BigDecimal("35.00"), "seller-1001", true));
        OrderService service = new OrderService(client);
        String id = service.createOrder("item-1001", "buyer-1001").id();
        doThrow(feignException(503)).doNothing().when(client).release("item-1001", id);
        assertThrows(OrderService.DependencyUnavailableException.class,
                () -> service.transition(id, "buyer-1001", "cancel"));
        assertEquals("CANCELLED", service.getOrder(id).status());
        assertEquals("CANCELLED", service.transition(id, "buyer-1001", "cancel").status());
    }

    @Test
    void enforcesOwnershipAndOrderStateTransitions() {
        ItemClient client = mock(ItemClient.class);
        when(client.getItem("item-1001")).thenReturn(
                new ItemView("item-1001", "教材", new BigDecimal("35.00"), "seller-1001", true));
        OrderService service = new OrderService(client);
        String id = service.createOrder("item-1001", "buyer-1001").id();
        assertThrows(OrderService.ForbiddenOrderException.class, () -> service.getOrder(id, "other"));
        assertThrows(OrderService.ForbiddenOrderException.class, () -> service.transition(id, "other", "pay"));
        assertThrows(OrderService.InvalidOrderException.class, () -> service.transition(id, "seller-1001", "ship"));
        assertEquals("PENDING_SHIPMENT", service.transition(id, "buyer-1001", "pay").status());
        assertThrows(OrderService.InvalidOrderException.class, () -> service.transition(id, "buyer-1001", "cancel"));
        assertEquals("SHIPPED", service.transition(id, "seller-1001", "ship").status());
        assertEquals("COMPLETED", service.transition(id, "buyer-1001", "receive").status());
        assertEquals("COMPLETED", service.getOrder(id, "buyer-1001").status());
        String cancelled = service.createOrder("item-1001", "buyer-1001").id();
        assertEquals("CANCELLED", service.transition(cancelled, "buyer-1001", "cancel").status());
        verify(client).reserve("item-1001", id);
        verify(client).release("item-1001", cancelled);
    }

    @Test
    void createsOrderOnlyAfterItemServiceValidation() {
        ItemClient itemClient = mock(ItemClient.class);
        when(itemClient.getItem("item-1001")).thenReturn(
                new ItemView("item-1001", "Java 编程教材", new BigDecimal("35.00"), "seller-1001", true));
        OrderService service = new OrderService(itemClient);

        OrderService.OrderView order = service.createOrder("item-1001", "buyer-1001");

        assertEquals("item-1001", order.itemId());
        assertEquals("seller-1001", order.sellerId());
        assertEquals(new BigDecimal("35.00"), order.price());
    }

    @Test
    void mapsMissingItemToInvalidOrder() {
        ItemClient itemClient = mock(ItemClient.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(itemClient.getItem("missing")).thenThrow(feignException(404));
        OrderService service = new OrderService(itemClient, jdbcTemplate);

        assertThrows(
                OrderService.InvalidOrderException.class,
                () -> service.createOrder("missing", "buyer-1001"));
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void mapsRemoteFailureToDependencyUnavailable() {
        ItemClient itemClient = mock(ItemClient.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(itemClient.getItem("item-1001")).thenThrow(feignException(503));
        OrderService service = new OrderService(itemClient, jdbcTemplate);

        assertThrows(
                OrderService.DependencyUnavailableException.class,
                () -> service.createOrder("item-1001", "buyer-1001"));
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void doesNotWriteOrderWhenItemIsNotOnSale() {
        ItemClient itemClient = mock(ItemClient.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(itemClient.getItem("item-1001")).thenReturn(
                new ItemView("item-1001", "Java 编程教材", new BigDecimal("35.00"), "seller-1001", false));
        OrderService service = new OrderService(itemClient, jdbcTemplate);

        assertThrows(
                OrderService.InvalidOrderException.class,
                () -> service.createOrder("item-1001", "buyer-1001"));
        verifyNoInteractions(jdbcTemplate);
    }

    private static FeignException feignException(int status) {
        Request request = Request.create(
                Request.HttpMethod.GET,
                "http://item-service/api/items/item-1001",
                Map.of(),
                null,
                StandardCharsets.UTF_8,
                null);
        Response response = Response.builder()
                .request(request)
                .status(status)
                .reason("remote failure")
                .headers(Map.of())
                .body(new byte[0])
                .build();
        return FeignException.errorStatus("GET /api/items/item-1001", response);
    }
}
