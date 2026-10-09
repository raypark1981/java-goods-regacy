package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import lombok.Getter;
import lombok.Setter;

/**
 * CU_CUST_INF (고객정보) 조회 결과 - 토스 결제 요청용 고객 표시정보.
 * customerEmail/customerName을 요청 파라미터로 받지 않고 이 VO로 직접 조회해서 채운다.
 */
@Getter
@Setter
public class CustInfoVO extends BaseVo {

    private static final long serialVersionUID = 1L;

    private String custNm;     // 고객명
    private String emailAddr;  // 이메일주소
}
