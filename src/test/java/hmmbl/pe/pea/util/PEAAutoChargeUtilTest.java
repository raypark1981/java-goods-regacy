package hmmbl.pe.pea.util;

import hmmbl.pe.pea.AutoChargeAmtType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PEAAutoChargeUtilTest {

    @Test
    void ROUND_UP_10K_기존_1만원_단위_올림과_한도_맞춤을_그대로_유지() {
        assertEquals(30000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.ROUND_UP_10K, 26200, 500000));
        assertEquals(10000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.ROUND_UP_10K, 2000, 500000));
        assertEquals(200, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.ROUND_UP_10K, 200, 200));     // 한도에 맞춰 1원 단위
        assertThrows(IllegalArgumentException.class,
                () -> PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.ROUND_UP_10K, 10, 10));           // 200원 미만 한도
    }

    @Test
    void EXACT_요청금액_그대로_1000원_단위만_허용() {
        assertEquals(1000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 1000, 500000));
        assertEquals(3000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 3000, 500000));
        assertEquals(26000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 26000, 500000));
        assertThrows(IllegalArgumentException.class, () -> PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 999, 500000));
        assertThrows(IllegalArgumentException.class, () -> PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 1500, 500000));
        assertThrows(IllegalArgumentException.class, () -> PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 0, 500000));
    }

    @Test
    void EXACT_최대충전가능금액_초과는_예외_딱_맞으면_허용() {
        assertEquals(5000, PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 5000, 5000));
        assertThrows(IllegalArgumentException.class, () -> PEAAutoChargeUtil.calculateChargeAmount(AutoChargeAmtType.EXACT, 6000, 5000));
    }

    @Test
    void 방식이_null이어도_EXACT로_처리해_엄격한_쪽으로_막는다() {
        assertThrows(IllegalArgumentException.class, () -> PEAAutoChargeUtil.calculateChargeAmount(null, 1500, 500000));
    }
}
