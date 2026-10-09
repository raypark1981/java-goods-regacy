package hmmbl.openapi.ordersheet.vo;

import hmfrnt.web.BaseVo;
import lombok.Getter;
import lombok.Setter;

/**
 * 주문서 연동정보를 DB에서 직접 조회할 때 쓰는 "자동충전 설정 + 1순위 계좌" 조회 결과 VO.
 * 외부 응답으로 그대로 내려가지 않는다 (계좌번호 전체를 들고 있어서, 응답에는 끝 4자리만 옮겨 담는다).
 */
@Getter
@Setter
public class OrderSheetAutoChrgVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    private String autoChrgYn;   // 자동충전여부 (Y/N)
    private String bankAcntNm;   // 1순위계좌 은행계좌이름(은행명)
    private String acntNo;       // 1순위계좌 계좌번호 (전체)
}
