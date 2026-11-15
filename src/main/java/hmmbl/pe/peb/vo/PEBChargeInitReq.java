package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 충전 화면(/pay/rechargePay) 초기 설정값 조회 더미 API 요청 DTO.
 */
public class PEBChargeInitReq {

    @Schema(description = "충전 화면 초기 설정값 조회 요청")
    @Getter
    @Setter
    public static class Init extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호. 보내지 않아도 된다 - 서버가 로그인 정보(세션)에서 받고(PELoginCustUtil) 요청 값은 무시한다", example = "TEST0001")
        private String mcustNo;
    }
}
