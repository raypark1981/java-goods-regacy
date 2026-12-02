package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 충전 화면(/pay/rechargePay) 초기 설정값 조회 더미 API 응답 DTO 모음.
 *
 * <p>화면이 처음 열릴 때 필요한 값을 한 번에 내려준다. 화면에 하드코딩돼 있던 값
 * (충전 가능 금액, 현재 잔액, 캠페인 목록, 연동계좌, 유의사항)을 그대로 옮긴 것이다.
 */
public class PEBChargeInitResVO {

    @Schema(description = "충전 화면 초기 설정값")
    @Getter
    @Setter
    public static class Init extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전 가능 금액(P). 입력 금액이 이 값을 넘으면 화면이 [충전하기]를 막는다", example = "1998000")
        private Integer chrgAvalPnt;

        @Schema(description = "현재 잔액(P)", example = "2000")
        private Integer avalPnt;

        @Schema(description = "진행 중인 충전 캠페인 목록. 비어 있으면 배너를 숨기고, 여러 건이면 건수만큼 배너를 반복 노출한다")
        private List<Campaign> campaignList;

        @Schema(description = "연동계좌(1순위 계좌). 없으면 null - 계좌 등록 화면으로 보내야 한다")
        private LinkedAcnt linkedAcnt;

        @Schema(description = "자동충전 설정 여부(AP_CUST_AUTO_CHRG_REQ_DTL.AUTO_CHRG_YN). 설정 이력이 없어도 N. N 이면 화면이 안내 팝업을 띄우고 충전 화면을 벗어난다", example = "Y")
        private String autoChrgYn;

        @Schema(description = "[?] 클릭 시 보여줄 충전 유의사항 목록")
        private List<Notice> noticeList;
    }

    @Schema(description = "충전 캠페인 1건 (CP_CAMP_MST + CP_OFR_MST 조회 결과 1행)")
    @Getter
    @Setter
    public static class Campaign extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "캠페인 ID (CAMP_ID)", example = "EN2610010191")
        private String campId;

        @Schema(description = "캠페인 문구 (CAMP_CNTN)", example = "h.point 5만원 이상 충전 시 3% 추가 적립")
        private String campCntn;

        @Schema(description = "캠페인 기간 문구 (CAMP_DATE). 괄호 포함, 시작·종료 연도가 같으면 종료 연도 생략", example = "(26년10월30일~11월20일)")
        private String campDate;

        @Schema(description = "혜택 유형 구분코드 (OFR_TYPE_GBCD)", example = "01")
        private String ofrTypeGbcd;
    }

    @Schema(description = "연동계좌 1건")
    @Getter
    @Setter
    public static class LinkedAcnt extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "충전계좌 순번(AP_CUST_CHRG_ACNT_MNG.ACNT_SEQ). [충전하기]가 이 값을 서버에 넘겨 계좌 정보를 찾는다", example = "1")
        private Integer acntSeq;

        @Schema(description = "은행명", example = "우리은행")
        private String bankName;

        @Schema(description = "마스킹된 계좌번호", example = "****7392")
        private String maskedAcntNo;

        @Schema(description = "충전 우선순위 (1=1순위)", example = "1")
        private Integer priority;
    }

    @Schema(description = "충전 유의사항 1건")
    @Getter
    @Setter
    public static class Notice extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "소제목", example = "충전 한도 안내")
        private String title;

        @Schema(description = "안내 문구", example = "1회 충전 금액은 충전 가능 금액을 넘을 수 없습니다.")
        private String content;
    }
}
