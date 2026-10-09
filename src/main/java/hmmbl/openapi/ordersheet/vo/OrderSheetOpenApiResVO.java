package hmmbl.openapi.ordersheet.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 참여사 주문서 Open API 응답 DTO 모음.
 * 임시 확인 TODO: 지금은 내부(hmmbl) 응답 필드명을 그대로 노출. 실제 파트너향 스펙은 별도 확정 필요.
 * (내부 응답을 convertValue로 그대로 옮겨 담기 때문에 PEAPtcoOrderSheetResVO와 필드명을 맞춰 둬야 한다)
 */
public class OrderSheetOpenApiResVO {

    @Getter
    @Setter
    public static class Info extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호")
        private String mcustNo;

        @Schema(description = "가용포인트", example = "2000")
        private Integer avlbPnt;

        @Schema(description = "자동충전여부 (Y=설정됨/ON, N=미설정/OFF)", example = "Y")
        private String autoChrgYn;

        @Schema(description = "연동계좌(자동충전 1순위 계좌). 자동충전 OFF이면 내려가지 않는다")
        private LinkAcnt linkAcnt;

        @Schema(description = "캠페인 노출여부 (Y/N)", example = "Y")
        private String campYn;

        @Schema(description = "캠페인 배너 목록")
        private List<Camp> campList;
    }

    @Getter
    @Setter
    public static class LinkAcnt extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "은행계좌이름(은행명)", example = "우리은행")
        private String bankAcntNm;

        @Schema(description = "계좌번호 끝 4자리", example = "7932")
        private String acntNoLast4;
    }

    @Getter
    @Setter
    public static class Camp extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "캠페인 안내 문구", example = "h.point 5만원 이상 충전 시 5% 추가적립")
        private String campMsg;

        @Schema(description = "캠페인 기간 (화면 표시용 문자열)", example = "6/14~6/20")
        private String campPeriod;
    }
}
