package io.github.hiroaaaa.ballsports.sport.volleyball.core;

public final class VolleyPracticeRules {
    public static final int REST = 36;
    public static final int IDLE = 100;

    private VolleyPracticeRules() {}

    public static boolean eligible(boolean task, boolean seated, boolean busy, boolean nearby, boolean recalled) {
        return task && !seated && !busy && nearby && !recalled;
    }

    public static boolean canToss(boolean match, boolean live, int stock, boolean token) {
        return !match && !live && stock>0 && !token;
    }

    public static boolean retain(boolean playerNear, boolean courtValid, boolean match, int idle) {
        return playerNear && courtValid && !match && idle < IDLE;
    }

    public static boolean receives(double distance, int id, double other, int partner,
                                   boolean lastHit, boolean partnerHit, boolean block) {
        if (!block && (lastHit || partnerHit)) return !lastHit;
        return distance < other || distance == other && id < partner;
    }
}
