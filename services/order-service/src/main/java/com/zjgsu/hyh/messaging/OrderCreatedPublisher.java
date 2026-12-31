/**发送订单创建消息 */
package com.zjgsu.hyh.messaging;

import com.zjgsu.hyh.service.OrderService.OrderView;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 在订单落库后发布订单创建事件。 */
@Component
@ConditionalOnProperty(name = "messaging.enabled", havingValue = "true")
public class OrderCreatedPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(OrderCreatedPublisher.class);
    private static final String EXCHANGE = "secondlight.orders";
    private static final String QUEUE = "secondlight.user.order-created.notifications";
    private static final String ROUTING_KEY = "order.created.v1";

    private final RabbitTemplate rabbitTemplate;
    private final JsonMapper mapper;

    public OrderCreatedPublisher(RabbitTemplate rabbitTemplate, JsonMapper mapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.mapper = mapper;
    }

    @Bean
    Declarables orderCreatedTopology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        Queue queue = new Queue(QUEUE);
        return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY));
    }

    public void publish(OrderView order) {
        String id = order.id();
        try {
            OrderCreated event = new OrderCreated(id, "OrderCreated", 1,
                    order.createdAt().toString(), id, order.buyerId());
            MessageProperties properties = new MessageProperties();
            properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            properties.setMessageId(id);
            CorrelationData correlation = new CorrelationData(id);
            rabbitTemplate.send(EXCHANGE, ROUTING_KEY,
                    new Message(mapper.writeValueAsBytes(event), properties), correlation);
            if (correlation.getFuture().get(3, TimeUnit.SECONDS).isAck() && correlation.getReturned() == null) {
                LOG.info("OrderCreated published eventId={} orderId={}", id, id);
            } else {
                LOG.warn("OrderCreated 投递未确认或未路由 orderId={}", id);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOG.warn("OrderCreated 发布确认中断 orderId={}", id, exception);
        } catch (Exception exception) {
            LOG.warn("OrderCreated 发布或确认失败 orderId={}", id, exception);
        }
    }

    private record OrderCreated(
            String eventId, String eventType, int schemaVersion, String occurredAt, String orderId, String buyerId) {
    }
}
