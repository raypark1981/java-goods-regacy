package hmmbl.pe.pea.util;

import hmmbl.pe.pea.AutoChargeAmtType;

/**
 * 자동충전 금액 산정 유틸.
 * 참고: docs/project/자동충전-금액-노출기준.md
 */
public final class PEAAutoChargeUtil {

    private static final int CHARGE_UNIT   = 10_000; // 1만 원 단위 올림
    private static final int MIN_CHARGE_AMT = 200;    // 최소 충전 가능 금액
    private static final int EXACT_CHARGE_UNIT = 1_000; // EXACT 방식: 충전 단위이자 최소 충전금액 (프론트 검증과 같은 기준을 서버에서도 막는다)

    private PEAAutoChargeUtil() {
    }

    /**
     * 부족금액을 1만 원 단위로 올림하여 자동충전 금액을 산정한다.
     * 단, 올림한 금액이 최대충전가능금액(한도 - 현재잔액)을 초과하면 한도를 넘길 수 없으므로
     * 최대충전가능금액에 맞춰 1원 단위로 충전한다. 최대충전가능금액이 최소 충전 가능 금액(200원)
     * 미만이면 충전 자체가 불가능하므로 예외를 던진다.
     * 문서(docs/project/자동충전-금액-노출기준.md) 시뮬레이션2 참조.
     *
     * 예) 부족금액 26,200원, 최대충전가능금액 여유 있음 -> 30,000원
     *     부족금액 200원, 최대충전가능금액 200원 -> 200원 (한도에 맞춰 1원 단위)
     *     부족금액 10원, 최대충전가능금액 10원 -> 예외(충전불가)
     *
     * @param shortageAmt      부족금액(요청금액)
     * @param maxChargeableAmt 최대충전가능금액 (한도 - 현재잔액)
     * @return 산정된 충전금액
     */
    public static int calculateChargeAmount(int shortageAmt, int maxChargeableAmt) {
        if (maxChargeableAmt < MIN_CHARGE_AMT) {
            throw new IllegalArgumentException(
                    "최대충전가능금액이 최소 기준(" + MIN_CHARGE_AMT + "원) 미만이라 충전할 수 없습니다.");
        }
        int chargeAmt = (int) (Math.ceil((double) shortageAmt / CHARGE_UNIT) * CHARGE_UNIT);
        if (chargeAmt > maxChargeableAmt) {
            return maxChargeableAmt;
        }
        return chargeAmt;
    }

    /**
     * 산정 방식(type)에 따라 충전금액을 정한다. 서비스는 이 메서드만 부른다.
     * ROUND_UP_10K 는 {@link #calculateChargeAmount(int, int)}, EXACT 는 {@link #validateExactChargeAmount(int, int)} 로 처리한다.
     */
    public static int calculateChargeAmount(AutoChargeAmtType type, int requestAmt, int maxChargeableAmt) {
        if (type == AutoChargeAmtType.ROUND_UP_10K) {
            return calculateChargeAmount(requestAmt, maxChargeableAmt);
        }
        return validateExactChargeAmount(requestAmt, maxChargeableAmt);
    }

    /**
     * 요청금액을 그대로 충전하되, 서버에서도 다음을 막는다. (올림/한도 맞춤 같은 금액 보정은 하지 않는다)
     *  - 1,000원 미만 또는 1,000원 단위가 아닌 금액
     *  - 최대충전가능금액(한도 - 현재잔액) 초과
     * 예) 5,000원 -> 5,000원 / 1,500원 -> 예외 / 500원 -> 예외 / 요청 20,000원, 최대충전가능 15,000원 -> 예외
     */
    public static int validateExactChargeAmount(int requestAmt, int maxChargeableAmt) {
        if (requestAmt < EXACT_CHARGE_UNIT || requestAmt % EXACT_CHARGE_UNIT != 0) {
            throw new IllegalArgumentException(
                    "충전금액은 " + EXACT_CHARGE_UNIT + "원 단위(최소 " + EXACT_CHARGE_UNIT + "원)여야 합니다. 요청금액: " + requestAmt + "원");
        }
        if (requestAmt > maxChargeableAmt) {
            throw new IllegalArgumentException(
                    "충전금액이 최대충전가능금액을 초과합니다. 요청금액: " + requestAmt + "원, 최대충전가능금액: " + maxChargeableAmt + "원");
        }
        return requestAmt;
    }
}
