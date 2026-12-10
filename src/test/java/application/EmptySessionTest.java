package application;

import domain.model.ActionRequest;
import domain.model.ActionType;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class EmptySessionTest {
    @Test
    void emptySessionHasNoActionsHistoryOrResult() {
        SetupSession session = new SetupSession();
        assertTrue(session.getAvailableActions().isEmpty());
        assertTrue(session.getAcceptedActions().isEmpty());
        assertTrue(session.getResult().isEmpty());
    }

    @ParameterizedTest(name = "SS-B03-{0}: action before starting")
    @EnumSource(value = ActionType.class, names = {"FOLD", "CHECK", "CALL"})
    void cannotActWithoutAMatch(ActionType type) {
        assertThrows(IllegalStateException.class,
                () -> new SetupSession().submitAction(new ActionRequest("missing", type)));
    }

    @Test
    void accountOperationsRequireAnAccountTable() {
        SetupSession session = new SetupSession();
        assertTrue(session.getTableFunds().isEmpty());
        assertTrue(session.getSessionNetChanges().isEmpty());
        assertThrows(IllegalStateException.class, session::prepareHandCompletion);
        assertThrows(IllegalStateException.class, session::refreshTableBalances);
        assertThrows(IllegalStateException.class, session::endTable);
        assertThrows(IllegalStateException.class, () -> session.addTableChips("unknown", 1));
    }
}
