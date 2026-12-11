package application;

import java.util.*;

/** Five distinct questions; translations never participate in scoring. */
public final class RecoveryChallenge {
    public static final int QUESTION_COUNT = 5;
    public static final int PASS_SCORE = 4;
    private final String id = UUID.randomUUID().toString();
    private final List<RecoveryQuestion> questions;

    RecoveryChallenge(List<RecoveryQuestion> questions) {
        this.questions = List.copyOf(questions);
    }

    public String getId() { return id; }
    public List<RecoveryQuestion> getQuestions() { return questions; }

    boolean passed(List<Integer> answers) {
        int correctAnswers = score(answers);
        return correctAnswers >= PASS_SCORE;
    }

    public int score(List<Integer> answers) {
        if (answers.size() != questions.size()) {
            throw new IllegalArgumentException("Answer every recovery question.");
        }
        int score = 0;
        for (int index = 0; index < questions.size(); index++) {
            int choice = answers.get(index);
            RecoveryQuestion question = questions.get(index);
            if (question.acceptsAnswer(choice)) {
                score++;
            }
        }
        return score;
    }
}
