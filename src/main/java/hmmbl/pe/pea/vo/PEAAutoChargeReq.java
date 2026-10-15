package hmmbl.pe.pea.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
        private String orderId;       // 토스 주문ID. POS 는 POS_+결제KEY 로 고정(재호출 이중결제 방지), 그 외엔 서버가 자동 생성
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
    }

    @Getter
    @Setter
    public static class AutoChrgInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(example = "TEST0001")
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
