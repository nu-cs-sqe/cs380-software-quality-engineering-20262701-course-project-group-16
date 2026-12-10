package desktop;

import application.AuthenticatedProfile;
import application.RecoveryChallenge;
import application.RecoveryOutcome;
import application.RecoveryQuestion;
import application.RecoveryService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Projects a challenge for its account and keeps the answer key in the engine. */
final class DesktopRecovery {
    private static final List<Integer> CHOICE_IDS = IntStream.range(0, RecoveryQuestion.CHOICES)
            .boxed().collect(Collectors.toUnmodifiableList());
    private final RecoveryService service;
    private final Map<String, RecoveryChallenge> challenges = new HashMap<>();

    DesktopRecovery(RecoveryService service) {
        this.service = service;
    }

    Map<String, Object> begin(AuthenticatedProfile account) {
        String id = account.getProfile().getProfileId();
        RecoveryChallenge challenge = challenges.computeIfAbsent(id, ignored -> service.begin());
        List<Map<String, Object>> questions = challenge.getQuestions().stream()
                .<Map<String, Object>>map(question -> Map.of(
                        "id", question.getId(), "choiceIds", CHOICE_IDS))
                .collect(Collectors.toUnmodifiableList());
        return Map.of("challengeId", challenge.getId(), "questions", questions);
    }

    RecoveryOutcome claim(AuthenticatedProfile account, DesktopRequest request) throws IOException {
        String id = account.getProfile().getProfileId();
        String challengeId = request.text("challengeId");
        RecoveryChallenge challenge = Optional.ofNullable(challenges.get(id))
                .filter(current -> current.getId().equals(challengeId))
                .orElseThrow(() -> new IllegalArgumentException("Choose the current challenge."));
        List<Integer> answers = new ArrayList<>();
        request.array("answers").forEach(value -> answers.add(
                Math.toIntExact(DesktopRequest.integer(value, "answers"))));
        return service.claim(account, challenge, answers);
    }

    void forget(String id) {
        challenges.remove(id);
    }
}
