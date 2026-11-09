package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import lombok.Getter;
import lombok.Setter;

/**
 * AP_AUTO_CHRG_REQN_HIS (자동충전요청이력, 난수 결제KEY 테이블) 결과 갱신용 VO.
 * C 승인 서버가 최초에 만든 행에 결제 API 가 결제키/승인번호/실충전금액/응답코드/응답메시지를 갱신한다 (새 행을 쌓지 않음).
 * 값이 null(문자열은 빈 문자열 포함)인 필드는 갱신하지 않는다.
 */
@Getter
@Setter
public class PEAAutoChrgReqnHisVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    private String stlmKey;            // 결제KEY (난수) - WHERE
    private String mcustNo;            // 통합고객번호 - WHERE
    private String tranTypeGbcd;       // 거래유형구분코드 (10=적립, 40=사용취소) - 갱신할 행을 특정 (WHERE)
    private Integer realChrgAmt;       // 실충전금액
    private String alcoTranId;         // 제휴사거래ID (토스 paymentKey, 취소 행은 취소 건의 transactionKey)
    private String alcoChrgAprvlNo;    // 제휴사충전승인번호 (나이스 충전 승인번호, 취소 행은 나이스 취소 승인번호)
    private String respCd;             // 응답코드 (성공 0000)
    private String respMsg;            // 응답메시지
    private String chgpId;             // 변경자ID
    private String chgpIp;             // 변경자IP
}
