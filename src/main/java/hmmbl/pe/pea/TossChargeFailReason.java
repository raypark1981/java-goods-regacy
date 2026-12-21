package hmmbl.pe.pea;

/**
 * 자동충전 실패 사유(알림톡 안내용). 토스 결제 실패 응답의 code 중 고객이 이해할 수 있는 사유와 매칭되는 것만 담는다.
 * 매칭되지 않는 토스 code(카드 관련, 요청값 오류, 토스 서버 오류 등)는 {@link #fromTossCode(String)} 가 기본값(TOSS_ERROR_DEFAULT)을 돌려주고,
 * 메시지는 "토스 결제 오류 : {code}" 가 되며 알림톡은 보내지 않는다.
 *
 * 이 enum 에 없는 기획서 실패사유
 *  - "충전가능금액 초과(50만/200만)": 토스가 아니라 우리 쪽 검증(PEAAutoChargeUtil)이라 여기서 다루지 않는다.
 *  (결제 승인 타임아웃은 토스 code 가 없어 fromTossCode 로는 나오지 않고, 토스 호출 통신 예외(CONN_ERROR)일 때 서비스가 PAYMENT_TIMEOUT 으로 직접 쓴다)
 *
 * code 는 우리 API 가 실패 응답으로 내려주는 코드다. 아직 정해지지 않은 사유는 null 이다(TODO 코드 확정되면 채운다).
 *
 * 토스 에러 코드 설명은 docs/toss-error-codes.md (nextjs-approuter 저장소) 참고.
 */
public enum TossChargeFailReason {

    /** 연동 계좌 잔액 부족 */
    BALANCE_SHORTAGE("연동 계좌 잔액 부족", "1255",
            "REJECT_ACCOUNT_PAYMENT", "REJECT_ACCOUNT_PAYMENT2"),

    /** 시스템 점검(은행점검). NOT_AVAILABLE_BANK 는 자동결제 실행 API 의 에러 목록에 없어 뺐다. */
    BANK_MAINTENANCE("시스템 점검(은행점검)", null,
            "FAILED_SYSTEM_CHECK_TIME"),

    /** 오픈뱅킹/출금 한도 초과 (오픈뱅킹 1회 200만 원, 1회 출금, 1일 출금) */
    WITHDRAW_LIMIT_EXCEEDED("오픈뱅킹/출금 한도 초과", null,
            "EXCEED_OPEN_BANKING_ONE_TIME_LIMIT",
            "EXCEED_MAX_ONE_TIME_WITHDRAW_AMOUNT",
            "EXCEED_MAX_ONE_DAY_WITHDRAW_AMOUNT"),

    /** 계좌상태이상(해지/사고/휴면). 토스는 해지/사고/휴면을 나누지 않고 계좌 이상 전반을 아래 코드로 준다. */
    ACCOUNT_STATUS_ABNORMAL("계좌상태이상(해지/사고/휴면)", null,
            "INVALID_STOPPED_ACCOUNT",
            "RESTRICTED_TRANSFER_ACCOUNT",
            "INVALID_ACCOUNT_INFO_RE_REGISTER",
            "INVALID_LEGAL_REGISTERED_ACCOUNT"),

    /**
     * 결제 승인 타임아웃(서버 통신간 데이터 유실). 토스가 주는 code 가 아니라, 토스 호출 중 우리 쪽 통신 예외(CONN_ERROR - 연결/응답 시간 초과, 연결 끊김)가
     * 났을 때 쓴다. 그래서 토스 code 는 없고 {@link #fromTossCode(String)} 로는 나오지 않는다.
     * 주의: 응답을 못 받았을 뿐 토스에서는 결제가 됐을 수도 있다(데이터 유실).
     */
    PAYMENT_TIMEOUT("결제 승인 타임아웃(서버 통신간 데이터 유실)", null),

    /**
     * 위 사유에 해당하지 않는 나머지 모든 토스 오류(기본값). 문구는 "토스 결제 오류 : {code}" 이고 {@link #toMessage(String)} 로 만든다.
     * 고객에게 토스 code 를 그대로 보여주면 안 되므로 알림톡 대상이 아니다({@link #isNotifiable()} 가 false).
     */
    TOSS_ERROR_DEFAULT("토스 결제 오류", null);

    private final String label;
    private final String code;
    private final String[] tossCodes;

    TossChargeFailReason(String label, String code, String... tossCodes) {
        this.label = label;
        this.code = code;
        this.tossCodes = tossCodes;
    }

    /** 알림톡에 보여줄 실패사유 문구 */
    public String getLabel() {
        return label;
    }

    /** 실패 응답으로 내려줄 코드. 정해지지 않은 사유는 null. */
    public String toCode() {
        return code;
    }

    /** 고객에게 알림톡으로 안내하는 사유인지. 기본값(TOSS_ERROR_DEFAULT)은 아니다. */
    public boolean isNotifiable() {
        return this != TOSS_ERROR_DEFAULT;
    }

    /**
     * 실패 메시지. 기본값(TOSS_ERROR_DEFAULT)은 "토스 결제 오류 : {detail}"(detail = 토스 code 등), 나머지는 사유 문구 그대로.
     */
    public String toMessage(String detail) {
        if (this == TOSS_ERROR_DEFAULT) {
            return label + " : " + detail;
        }
        return label;
    }

    /** 토스 에러 code 에 맞는 실패 사유. 매칭되는 사유가 없거나 code 가 비어 있으면 기본값(TOSS_ERROR_DEFAULT). null 을 돌려주지 않는다. */
    public static TossChargeFailReason fromTossCode(String tossCode) {
        if (tossCode == null || tossCode.trim().isEmpty()) {
            return TOSS_ERROR_DEFAULT;
        }
        String code = tossCode.trim();
        for (TossChargeFailReason reason : values()) {
            for (String candidate : reason.tossCodes) {
                if (candidate.equals(code)) {
                    return reason;
                }
            }
        }
        return TOSS_ERROR_DEFAULT;
    }
}
