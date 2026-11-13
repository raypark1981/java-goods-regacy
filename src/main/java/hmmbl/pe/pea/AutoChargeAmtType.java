package hmmbl.pe.pea;

/**
 * 자동충전 금액 산정 방식. 요청 경로(API)별로 서버가 정하며 클라이언트가 지정할 수 없다.
 * (Charge.chargeAmtType 은 @JsonIgnore - 요청 JSON 으로 받지 않는다.)
 */
public enum AutoChargeAmtType {

    /** 요청금액을 그대로 충전. 1,000원 단위·최소 1,000원이 아니거나 최대충전가능금액을 넘으면 충전하지 않고 예외. (/autoCharge) */
    EXACT,

    /** 부족금액을 1만 원 단위로 올림. 올림액이 최대충전가능금액을 넘으면 최대충전가능금액으로 충전. (/autoChargePos, POS 승인 서버) */
    ROUND_UP_10K
}
