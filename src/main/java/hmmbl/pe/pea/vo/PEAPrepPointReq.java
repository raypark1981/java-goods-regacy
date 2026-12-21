package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

/**
 * 선불충전 내역 API 요청 DTO 모음.
 */
public class PEAPrepPointReq {

    @Getter
    @Setter
    public static class CnclInquiry extends BaseVo {
        private static final long serialVersionUID = 1L;

        // 로그인 정보에서 채운다(컨트롤러). 요청 JSON 으로는 받지 않는다.
        @com.fasterxml.jackson.annotation.JsonIgnore
        private String mcustNo;

        @Schema(example = "30001234", description = "충전(적립) 행의 ALCO_CHRG_APRVL_NO. 취소 승인번호가 아니다")
        private String alcoChrgAprvlNo;
    }
}
