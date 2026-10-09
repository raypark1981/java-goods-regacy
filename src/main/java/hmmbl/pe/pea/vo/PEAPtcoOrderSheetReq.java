package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 참여사(제휴사) 주문서 연동정보 조회 요청 DTO 모음.
 */
public class PEAPtcoOrderSheetReq {

    @Schema(description = "참여사 주문서 연동정보 조회 요청")
    @Getter
    @Setter
    public static class Info extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호", example = "TEST0001")
        private String mcustNo;

        @Schema(description = "참여사ID", example = "999")
        private String ptcoId;

        @Schema(description = "참여사채널ID", example = "999")
        private String ptcoChId;
    }
}
