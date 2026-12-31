/**接收消息并记录通知处理日志 */
package com.zjgsu.hyh.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 消费订单创建事件并记录订单通知处理结果。 */
@Component
@ConditionalOnProperty(name = "messaging.enabled", havingValue = "true")
public class OrderCreatedConsumer {
    private static final Logger LOG = LoggerFactory.getLogger(OrderCreatedConsumer.class);
    private final JsonMapper mapper;

    public OrderCreatedConsumer(JsonMapper mapper) {
        this.mapper = mapper;
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(value = "secondlight.user.order-created.notifications", durable = "true"),
            exchange = @Exchange(value = "secondlight.orders", type = "topic"),
            key = "order.created.v1"))
    public void consume(Message message) {
        var event = mapper.readTree(message.getBody());
        String eventId = event.path("eventId").asText("");
        String orderId = event.path("orderId").asText("");
        if (!"OrderCreated".equals(event.path("eventType").asText())
                || event.path("schemaVersion").asInt() != 1
                || eventId.isBlank() || orderId.isBlank()
                || event.path("buyerId").asText("").isBlank()) {
            throw new IllegalArgumentException("无效的 OrderCreated 消息");
        }
        LOG.info("OrderCreated consumed eventId={} orderId={}", eventId, orderId);
    }
}
