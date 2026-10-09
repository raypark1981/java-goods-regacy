package hmmbl.pe.pea.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 참여사(제휴사) 주문서 연동정보 조회 응답 DTO 모음.
 * 제휴사 주문서의 "포인트/상품권/마일리지" 영역(가용포인트, 자동충전 ON/OFF, 연동계좌, 캠페인 배너)을 그리는 데 필요한 값만 담는다.
 */
public class PEAPtcoOrderSheetResVO {

    @Schema(description = "참여사 주문서 연동정보")
    @Getter
    @Setter
    public static class Info extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "통합회원번호", example = "TEST0001")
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

    @Schema(description = "연동계좌 (외부 노출용 - 계좌번호 전체는 내려주지 않는다)")
    @Getter
    @Setter
    public static class LinkAcnt extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "은행계좌이름(은행명)", example = "우리은행")
        private String bankAcntNm;

        @Schema(description = "계좌번호 끝 4자리", example = "7932")
        private String acntNoLast4;
    }

    @Schema(description = "캠페인 배너 1건")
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
