package hmmbl.pe.pea.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import hmmbl.pe.pea.AutoChargeAmtType;
import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 자동충전 결제 API 요청 DTO 모음. 엔드포인트별로 실제 쓰는 필드만 나눠서 Swagger 문서에
 * 불필요한 필드가 노출되지 않게 한다.
 */
public class PEAAutoChargeReq {

    @Getter
    @Setter
    public static class BillingAuthIssue extends BaseVo {
        private static final long serialVersionUID = 1L;

        private String mcustNo;     // 통합고객번호
        private String authKey;     // 토스 빌링 인증키 (successUrl 수신값)
        private String customerKey; // 토스 고객 식별값

        @Schema(example = "TRANSFER")
        private String payMethod;   // 결제수단 (PayMethod 코드값)

        @Schema(description = "예약충전 화면에서의 계좌 등록 여부. Y 이면 자동충전 1/2순위를 밀어내는 로직을 타지 않고 계좌만 등록한다. "
                + "N/미입력이면 기존처럼 새 계좌를 자동충전 1순위로 등록(기존 1순위는 2순위로 이동)한다.", example = "N")
        private String rsvChrgYn;
    }

    @Getter
    @Setter
    public static class Charge extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo;       // 통합고객번호 (회사: 세션 / POS: 난수 결제KEY 로 조회)

        @Schema(example = "30000")
        private int chargeAmt;        // 충전금액

        @Schema(example = "자동충전 테스트")
        private String orderName;     // 주문명

        @Schema(description = "결제에 쓸 등록계좌 순번. 미입력(null/0) 시 자동충전 1순위 계좌를 쓴다.")
        private Integer acntSeq;      // 등록계좌순번 (null/0 이면 1순위. autoChargePos 는 비워서 넘김)

        // 아래 3개는 클라이언트 JSON 으로 받지 않는다(@JsonIgnore) - 서버가 채워서 서비스에 넘길 때만 쓴다.
        @JsonIgnore
        private String customerEmail; // 고객 이메일 (회사: 세션 / POS: DB 조회). 토스 결제 요청용

        @JsonIgnore
        private String customerName;  // 고객명 (회사: 세션 / POS: DB 조회). 토스 결제 요청용

        @JsonIgnore
        private String stlmKey;       // 난수 결제KEY. POS 요청이면 값이 있고, 있으면 결제 결과를 난수 테이블(AP_AUTO_CHRG_REQN_HIS)에 갱신한다

        @JsonIgnore
        private String orderId;       // 토스 주문ID. POS 는 POS_+결제KEY 로 고정(재호출 이중결제 방지), 그 외엔 서버가 자동 생성

        // [테스트 전용] 토스가 이 에러 코드로 결제를 실패시키게 한다. 예) REJECT_ACCOUNT_PAYMENT(잔액부족), REJECT_CARD_PAYMENT(한도초과/잔액부족)
        // 값이 있으면 토스 빌링 결제 요청에 TossPayments-Test-Code 헤더로 실어 보낸다. (서비스에서 테스트 키일 때만 적용, 실제 키에서는 무시)
        // Swagger 에는 숨기지만(@Schema hidden) body 로는 받는다. 그래서 @JsonIgnore 는 쓰지 않는다. (@JsonIgnore 면 body 에 넣어도 무시된다)
        @Schema(hidden = true)
        private String tossTestCode;

        // 금액 산정 방식. 기본은 EXACT(요청금액 그대로, 1,000원 단위 검증). POS 경로(selectAutoChrgTargetInfo)만 ROUND_UP_10K 로 바꾼다.
        // 클라이언트가 JSON 으로 올림 방식을 고르지 못하게 @JsonIgnore.
        @JsonIgnore
        private AutoChargeAmtType chargeAmtType = AutoChargeAmtType.EXACT;
    }

    /** POS 승인 서버(C)가 호출하는 자동충전 요청(난수 결제KEY). 충전금액은 받지 않고 결제KEY로 DB(AP_AUTO_CHRG_REQN_HIS)에서 조회한다. */
    @Getter
    @Setter
    public static class ChargeRanNum extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001", description = "선택. 없으면 결제KEY 로 조회한 고객번호를 쓴다. 있으면 결제KEY 의 고객과 일치해야 한다.")
        private String mcustNo;       // 통합고객번호 (선택)

        @Schema(example = "POSKEY00000000000001", description = "C 승인 서버가 AP_AUTO_CHRG_REQN_HIS 에 저장한 난수 결제KEY")
        private String stlmKey;       // 결제KEY (난수)
    }

    @Getter
    @Setter
    public static class Cancel extends BaseVo {
        private static final long serialVersionUID = 1L;

        private String mcustNo;      // 통합고객번호
        private String paymentKey;   // 취소할 토스 결제키
        private String cancelReason; // 취소 사유

        @Schema(example = "TRANSFER")
        private String payMethod;    // 결제수단 (PayMethod 코드값)

        // 아래 2개는 클라이언트 JSON 으로 받지 않는다(@JsonIgnore) - POS 취소(autoChargeCancelPos)가 서버에서 채울 때만 쓴다.
        @JsonIgnore
        private String stlmKey;         // 난수 결제KEY. 있으면 취소 결과를 난수 테이블(AP_AUTO_CHRG_REQN_HIS)의 사용취소(40) 행에 갱신한다
        @JsonIgnore
        private String alcoChrgAprvlNo; // 원 충전의 나이스 충전 승인번호. 있으면 토스 취소 뒤에 나이스 충전 취소도 호출한다
    }

    /** POS 승인 서버(C)가 호출하는 자동충전 취소 요청(난수 결제KEY). 취소할 결제는 결제KEY 로 원 충전(10) 행에서 조회한다. */
    @Getter
    @Setter
    public static class CancelRanNum extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001", description = "선택. 없으면 결제KEY 로 조회한 고객번호를 쓴다. 있으면 결제KEY 의 고객과 일치해야 한다.")
        private String mcustNo;       // 통합고객번호 (선택)

        @Schema(example = "POSKEY00000000000001", description = "원 충전(10)과 같은 난수 결제KEY. C 가 사용취소(40) 행을 같은 키로 만들어 둔다")
        private String stlmKey;       // 결제KEY (난수)

        @Schema(example = "고객 사용취소", description = "선택. 없으면 기본 사유를 쓴다")
        private String cancelReason;  // 취소 사유 (선택)
    }

    @Getter
    @Setter
    public static class AutoChrgInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합고객번호. 보내지 않아도 된다 - 서버가 로그인 정보(세션)에서 받는다(PELoginCustUtil)", example = "TEST0001")
        private String mcustNo; // 통합고객번호
    }

    @Getter
    @Setter
    public static class AutoChrgSet extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo;      // 통합고객번호

        @Schema(example = "1")
        private Integer pty1AcntSeq; // 1순위계좌순번

        @Schema(example = "2")
        private Integer pty2AcntSeq; // 2순위계좌순번
    }

    @Getter
    @Setter
    public static class AutoChrgUnset extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호
    }

    @Getter
    @Setter
    public static class RsvChrgInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호
    }

    @Getter
    @Setter
    public static class RsvChrgSet extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo;          // 통합고객번호

        @Schema(example = "", description = "미입력 시 신규 등록(채번), 값이 있으면 해당 건 수정")
        private Integer reqSeq;          // 신청순번

        @Schema(example = "1")
        private Integer pty1AcntSeq;     // 1순위계좌순번

        @Schema(example = "2")
        private Integer pty2AcntSeq;     // 2순위계좌순번

        @Schema(example = "01", description = "예약충전방법구분코드 (금액부족/지정일)")
        private String rsvChrgMthdGbcd;

        @Schema(example = "01", description = "예약충전주기구분코드 (매월/매주)")
        private String rsvChrgPridGbcd;

        @Schema(example = "", description = "예약충전일구분코드 (01=일~07=토, 매주 선택 시만 입력)")
        private String rsvChrgDluGbcd;

        @Schema(example = "15", description = "예약충전일 (1~31, 매월 선택 시만 입력. 그 달에 없는 날은 말일에 충전)")
        private String rsvChrgDlu;

        @Schema(example = "01", description = "예약기준금액구분코드 (만원~30만원/직접입력)")
        private String rsvBsicAmtGbcd;

        @Schema(example = "30000")
        private Integer rsvBsicAmt;      // 예약기준금액

        @Schema(example = "30000")
        private Integer rsvChrgAmt;      // 예약충전금액 (배치가 결제할 고정 금액)
    }

    @Getter
    @Setter
    public static class RsvChrgUnset extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호

        @Schema(example = "1")
        private Integer reqSeq; // 해제할 예약충전 신청순번
    }

    @Getter
    @Setter
    public static class PntPriorityInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호
    }

    @Getter
    @Setter
    public static class PntPrioritySet extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호

        @Schema(example = "02", description = "포인트유형구분코드 (01=일반, 02=충전)")
        private String pntTypeGbcd;
    }

    @Getter
    @Setter
    public static class ChrgAcntInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호

        @Schema(description = "목록 구분. Y=예약충전 계좌목록(계좌 등록된 순), N/미입력=자동충전 계좌목록(자동충전 1순위, 2순위 먼저, 나머지는 등록된 순)", example = "N")
        private String rsvChrgYn;
    }

    @Getter
    @Setter
    public static class ChrgAcntDelete extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
        private String mcustNo; // 통합고객번호

        @Schema(example = "1")
        private Integer acntSeq; // 삭제할 계좌 순번
    }
}
