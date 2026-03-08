package com.bank.notification.infrastructure.kafka.consumer;

import com.bank.common.events.KafkaTopics;
import com.bank.common.events.account.AccountEvent;
import com.bank.common.events.transaction.TransferEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Notification Service — reacts to domain events and sends user notifications.
 *
 * This service is intentionally SIMPLE and STATELESS.
 * It reads events and triggers notifications (email/SMS/push).
 *
 * Key principle: notification failures should NOT fail the main business flow.
 * Events have already been processed by account/transaction services.
 * If a notification fails, we log it and move on (or send to DLQ for retry).
 *
 * In production, integrate with: AWS SES, Twilio, Firebase, etc.
 */
@Slf4j
@Component
public class NotificationConsumer {

    @KafkaListener(
        topics = KafkaTopics.ACCOUNT_EVENTS,
        groupId = KafkaTopics.NOTIFICATION_SERVICE_GROUP
    )
    public void onAccountEvent(AccountEvent event) {
        switch (event) {
            case AccountEvent.AccountCreated e  -> notifyAccountCreated(e);
            case AccountEvent.MoneyDeposited e  -> notifyDeposit(e);
            case AccountEvent.MoneyWithdrawn e  -> notifyWithdrawal(e);
            case AccountEvent.AccountFrozen e   -> notifyAccountFrozen(e);
            case AccountEvent.AccountClosed e   -> notifyAccountClosed(e);
        }
    }

    @KafkaListener(
        topics = KafkaTopics.TRANSFER_EVENTS,
        groupId = KafkaTopics.NOTIFICATION_SERVICE_GROUP
    )
    public void onTransferEvent(TransferEvent event) {
        switch (event) {
            case TransferEvent.TransferCompleted e  -> notifyTransferCompleted(e);
            case TransferEvent.TransferFailed e     -> notifyTransferFailed(e);
            case TransferEvent.ReservationFailed e  -> notifyReservationFailed(e);
            default -> { /* not all events need notifications */ }
        }
    }

    private void notifyAccountCreated(AccountEvent.AccountCreated e) {
        log.info("[NOTIFICATION] Welcome email → ownerId={}, accountId={}, balance={} {}",
            e.ownerId(), e.aggregateId(), e.initialBalance(), e.currency());
        // emailService.sendWelcome(e.ownerId(), e.aggregateId());
    }

    private void notifyDeposit(AccountEvent.MoneyDeposited e) {
        log.info("[NOTIFICATION] Deposit alert → accountId={}, amount={} {}, balance={}",
            e.aggregateId(), e.amount(), e.currency(), e.balanceAfter());
        // pushNotification: "Deposit of €X received. Balance: €Y"
    }

    private void notifyWithdrawal(AccountEvent.MoneyWithdrawn e) {
        log.info("[NOTIFICATION] Withdrawal alert → accountId={}, amount={} {}",
            e.aggregateId(), e.amount(), e.currency());
        // Trigger fraud alert if amount > threshold
        if (e.amount().compareTo(BigDecimal.valueOf(10_000)) > 0) {
            log.warn("[FRAUD-ALERT] Large withdrawal detected: accountId={}, amount={}",
                e.aggregateId(), e.amount());
            // fraudAlertService.flag(e.aggregateId(), e.amount());
        }
    }

    private void notifyAccountFrozen(AccountEvent.AccountFrozen e) {
        log.warn("[NOTIFICATION] Account frozen alert → accountId={}, reason={}",
            e.aggregateId(), e.reason());
        // Priority: SMS + Email immediately
    }

    private void notifyAccountClosed(AccountEvent.AccountClosed e) {
        log.info("[NOTIFICATION] Account closed → accountId={}", e.aggregateId());
    }

    private void notifyTransferCompleted(TransferEvent.TransferCompleted e) {
        log.info("[NOTIFICATION] Transfer complete → transferId={}, from={}, to={}, amount={}",
            e.aggregateId(), e.sourceAccountId(), e.targetAccountId(), e.amount());
    }

    private void notifyTransferFailed(TransferEvent.TransferFailed e) {
        log.warn("[NOTIFICATION] Transfer failed → transferId={}, reason={}",
            e.aggregateId(), e.reason());
        // email: "Your transfer of €X has failed. Reason: Y. Funds returned."
    }

    private void notifyReservationFailed(TransferEvent.ReservationFailed e) {
        log.warn("[NOTIFICATION] Transfer rejected → transferId={}, reason={}",
            e.aggregateId(), e.reason());
        // email: "Your transfer could not be processed. Reason: Insufficient funds."
    }
}
