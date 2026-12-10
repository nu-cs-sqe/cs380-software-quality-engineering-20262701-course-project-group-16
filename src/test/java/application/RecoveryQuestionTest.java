package application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryQuestionTest {
    @Tag("unit")
    @Test
    void bankHasTenDistinctQuestionIdsAndThePokerAnswerKey() {
        assertEquals(10, RecoveryQuestion.BANK.size());
        Set<String> questionIds = new java.util.HashSet<>();
        Map<String, Integer> key = Map.of("blinds", 1, "fold", 2, "private", 0,
                "board", 1, "allIn", 2, "refund", 0, "sidePot", 1, "tie", 2, "quit", 0,
                "topUp", 1);
        for (RecoveryQuestion question : RecoveryQuestion.BANK) {
            assertTrue(questionIds.add(question.getId()));
            assertEquals(key.get(question.getId()).intValue(), question.correctChoice(),
                    question.getId());
        }
    }

    @Tag("integration")
    @Test
    void challengeRequiresOneListedChoicePerQuestion() {
        RecoveryChallenge quiz = new RecoveryChallenge(RecoveryQuestion.BANK.subList(0, 5));
        assertEquals(5, quiz.score(RecoveryIntegrationTest.answers(quiz, 0)));
        assertThrows(UnsupportedOperationException.class, () -> quiz.getQuestions().clear());
        assertThrows(IllegalArgumentException.class, () -> quiz.score(List.of()));
        assertThrows(IllegalArgumentException.class, () -> quiz.score(List.of(-1, 0, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> quiz.score(List.of(3, 0, 0, 0, 0)));
    }

    @Tag("unit")
    @Test
    void eachChallengeSamplesFiveDistinctQuestions() {
        RecoveryStore unused = claim -> {
            throw new AssertionError("Selecting questions must not grant a reward");
        };
        RecoveryService recovery = new RecoveryService(
                FundedTableFixture.preauthenticatedProfiles(), unused, Clock.systemUTC(), 17);
        List<RecoveryQuestion> first = recovery.begin().getQuestions();
        List<RecoveryQuestion> second = recovery.begin().getQuestions();
        assertEquals(5, Set.copyOf(first).size());
        assertEquals(5, Set.copyOf(second).size());
        assertNotEquals(first, second);
    }
}
