package hmmbl.pe.pea.util;

/**
 * 자동충전 금액 산정 유틸.
 * 참고: docs/project/자동충전-금액-노출기준.md
 */
public final class PEAAutoChargeUtil {

    private static final int CHARGE_UNIT   = 10_000; // 1만 원 단위 올림
    private static final int MIN_CHARGE_AMT = 200;    // 최소 충전 가능 금액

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
}
