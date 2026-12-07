package io.github.hiroaaaa.ballsports.mahjong.core.wagering;

/**
 * 下注校验结果。
 */
public final class WageringValidationResult {

    private final boolean accepted;
    private final String errorKey;
    private final String expectedItemId;
    private final int expectedCount;

    private WageringValidationResult(boolean accepted, String errorKey, String expectedItemId, int expectedCount) {
        this.accepted = accepted;
        this.errorKey = errorKey == null ? "" : errorKey;
        this.expectedItemId = expectedItemId == null ? "" : expectedItemId;
        this.expectedCount = expectedCount;
    }

    public static WageringValidationResult ok() {
        return new WageringValidationResult(true, "", "", 0);
    }

    public static WageringValidationResult rejected(String errorKey, String expectedItemId, int expectedCount) {
        return new WageringValidationResult(false, errorKey, expectedItemId, expectedCount);
    }

    public boolean isAccepted() {
        return accepted;
    }

    public String getErrorKey() {
        return errorKey;
    }

    public String getExpectedItemId() {
        return expectedItemId;
    }

    public int getExpectedCount() {
        return expectedCount;
    }
}
