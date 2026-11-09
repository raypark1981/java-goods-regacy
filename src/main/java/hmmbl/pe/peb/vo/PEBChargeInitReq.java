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

        @Schema(description = "통합회원번호 (더미라 값은 쓰지 않는다. 실제 구현에서는 세션/토큰에서 꺼내는 것을 권장)", example = "TEST0001")
        private String mcustNo;
    }
}
