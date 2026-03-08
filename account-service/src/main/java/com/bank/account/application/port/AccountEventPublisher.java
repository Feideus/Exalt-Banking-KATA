package com.bank.account.application.port;

import com.bank.account.domain.event.AccountDomainEvent;

/**
 * Outbound port for publishing domain events.
 * The domain/application layer depends only on this interface;
 * the Kafka implementation lives in the infrastructure layer.
 */
public interface AccountEventPublisher {
    void publish(AccountDomainEvent event);
}
