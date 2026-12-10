package persistence;

import application.HandCompletion;
import domain.model.Statistic;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Deterministic saved payload used to distinguish a retry from a conflicting hand. */
final class HandReceipt {
    private final StringBuilder receipt = new StringBuilder();
    private final String handId;

    private HandReceipt(String handId) {
        this.handId = handId;
    }

    static String encode(HandCompletion hand) {
        return new HandReceipt(hand.getHandId()).encodePayload(hand);
    }

    private String encodePayload(HandCompletion hand) {
        appendField(hand.getSessionId());
        receipt.append('|');
        Map<String, HandCompletion.AccountChange> accounts = new TreeMap<>(hand.getAccounts());
        for (Map.Entry<String, HandCompletion.AccountChange> entry : accounts.entrySet()) {
            appendAccount(entry.getKey(), entry.getValue());
        }
        receipt.append('|');
        Map<String, Long> botChanges = new TreeMap<>(hand.getBotChanges());
        for (Map.Entry<String, Long> entry : botChanges.entrySet()) {
            appendField(entry.getKey());
            appendField(entry.getValue());
        }
        return receipt.toString();
    }

    private void appendAccount(String id, HandCompletion.AccountChange change) {
        requireAccountResult(id, change);
        appendField(id);
        appendField(change.getBalanceBefore());
        appendField(change.getStartingStack());
        appendField(change.getEndingStack());
        for (Statistic statistic : Statistic.values()) {
            appendField(change.getStatistics().getCounts().get(statistic));
        }
    }

    private void requireAccountResult(String id, HandCompletion.AccountChange change) {
        if (id.isBlank() || !id.equals(change.getAccountId())
                || !change.getStatistics().getCompletedHandIds().equals(Set.of(handId))) {
            throw new IllegalArgumentException("Account and completed hand identities must match.");
        }
        if (change.getStartingStack() < 0 || change.getStartingStack() > change.getBalanceBefore()
                || change.getEndingStack() < 0) {
            throw new IllegalArgumentException("Table stacks must fit the account funds.");
        }
    }

    private void appendField(Object value) {
        String text = value.toString();
        receipt.append(text.length()).append(':').append(text);
    }
}
