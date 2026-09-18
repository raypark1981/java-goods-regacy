package hmmbl.pe.peb.vo;

import hmfrnt.web.BaseVo;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 포인트충전 홈페이지 화면(충전방법) API 응답 DTO 모음.
 *
 * <p>2026-09 회사 실소스(waslog_mobile) 캡처 기준으로 응답 모양을 재구성함.
 * 기존엔 {@code maxChargeAmount}/{@code chargeAmountUnit}/{@code paymentMethods} 같은
 * 단순 더미 모양이었는데, 실제로는 {@code {code, data:{tcndList, hdgm}}} 형태로
 * 훨씬 많은 정보(약관, 배너, PG clientKey, 결제수단별 혜택, 보유/충전가능포인트 등)를 내려줌.
 *
 * <p>주의: 최상위가 {@link hmfrnt.web.ResultData}(result/message/data)가 아니라
 * 캡처에 그대로 나온 {@code {code, data}} 모양을 따름 - 이 화면 API만 이 프로젝트의
 * 다른 API들과 응답 포맷이 다름(회사 실소스 원본 그대로).
 */
public class PEBChargeResVO {

    /** 최상위 응답. {@code {code, data}} - ResultData 아님, 실캡처 그대로. */
    @Schema(description = "충전방법 화면 초기 로딩 응답 (최상위)")
    @Getter
    @Setter
    public static class ChargeWebInfoRes extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "응답 코드", example = "0000")
        private String code;

        @Schema(description = "응답 데이터")
        private ChargeWebInfo data;
    }

    @Schema(description = "충전방법 화면 데이터")
    @Getter
    @Setter
    public static class ChargeWebInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "약관 목록 (PG사 이용약관/개인정보수집 등)")
        private List<TcndInfo> tcndList;

        @Schema(description = "현대(hdgm) 충전방법 화면 본문 데이터")
        private HdgmInfo hdgm;
    }

    @Schema(description = "약관 1건")
    @Getter
    @Setter
    public static class TcndInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "약관유형코드", example = "31")
        private String tcndTypeCd;

        @Schema(description = "약관버전번호", example = "0001")
        private String tcndVerNo;

        @Schema(description = "약관유형명", example = "NICE페이먼츠 이용약관")
        private String tcndTypeNm;

        @Schema(description = "필수동의약관여부", example = "Y")
        private String mndrAgrTcndYn;

        @Schema(description = "마케팅활용필수동의여부", example = "N")
        private String mktgUtlzMndrAgrYn;
    }

    @Schema(description = "충전방법 화면 본문")
    @Getter
    @Setter
    public static class HdgmInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "배너1 정보 (없으면 null)")
        private BannerInfo banner1;

        @Schema(description = "배너2 정보 (없으면 null)")
        private BannerInfo banner2;

        @Schema(description = "접속 디바이스 구분 (pc/mobile 등)", example = "pc")
        private String deviceType;

        @Schema(description = "토스페이먼츠 clientKey (카드/간편결제용 - 노출돼도 되는 공개키)")
        private ClientKeyInfo clientKey;

        @Schema(description = "PG(결제대행사) 정보")
        private PosPgInfo posPgInf;

        @Schema(description = "결제수단별 혜택 목록")
        private List<StlmBnftInfo> stlmBnftList;

        @Schema(description = "가용포인트(현재 보유 충전포인트)", example = "50000")
        private Long avalPnt;

        @Schema(description = "대기포인트", example = "0")
        private Long waitPnt;

        @Schema(description = "충전가능포인트 (보유한도 - 가용포인트)", example = "450000")
        private Long chrgAvalPnt;

        @Schema(description = "간편결제 등록여부", example = "N")
        private String simpStlmIdYn;

        @Schema(description = "본인인증여부", example = "N")
        private String certYn;

        @Schema(description = "응답 코드 (hdgm 자체 코드)", example = "0000")
        private String code;

        @Schema(description = "응답 메시지")
        private String message;

        @Schema(description = "선불카드번호(마스킹)", example = "8663100100105540")
        private String prepCrdNo;
    }

    /**
     * 배너 1건. PC/모바일웹 각각 Ptc1(참여사1)의 이미지 첨부링크/파일번호/설명 +
     * Ptc3(참여사3)의 이미지 첨부파일번호(1과 3만 있고 2는 없음 - 2026-09 실캡처로 확인)
     * + 전체 노출여부로 구성.
     */
    @Schema(description = "배너 1건")
    @Getter
    @Setter
    public static class BannerInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "PC용 배너(참여사1) 이미지 첨부링크URL")
        private String pcPtc1ImgAtchLinkUrl;

        @Schema(description = "PC용 배너(참여사1) 이미지 첨부파일번호")
        private String pcPtc1ImgAtflNo;

        @Schema(description = "PC용 배너(참여사1) 이미지 설명")
        private String pcPtc1ImgDesc;

        @Schema(description = "PC용 배너(참여사3) 이미지 첨부파일번호")
        private String pcPtc3ImgAtflNo;

        @Schema(description = "모바일웹용 배너(참여사1) 이미지 링크URL")
        private String mblWebPtc1ImgLinkUrl;

        @Schema(description = "모바일웹용 배너(참여사1) 이미지 첨부파일번호")
        private String mblWebPtc1ImgAtflNo;

        @Schema(description = "모바일웹용 배너(참여사1) 이미지 설명")
        private String mblWebPtc1ImgDesc;

        @Schema(description = "모바일웹용 배너(참여사3) 이미지 첨부파일번호")
        private String mblWebPtc3ImgAtflNo;

        @Schema(description = "웹 노출여부", example = "Y")
        private String webDispYn;
    }

    @Schema(description = "PG clientKey (결제수단 그룹별)")
    @Getter
    @Setter
    public static class ClientKeyInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "카드용 clientKey", example = "test_ck_24xLea5zVARMBGnMNlp7rQAMYNwW")
        private String card;

        @Schema(description = "간편결제용 clientKey", example = "test_ck_XZYkKL4Mrj1YmzON9OzkV0zJwIEW")
        private String simp;
    }

    @Schema(description = "PG(결제대행사) 정보")
    @Getter
    @Setter
    public static class PosPgInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "PG서비스코드", example = "01")
        private String srvCd;

        @Schema(description = "PG서비스명", example = "TOSS")
        private String srvCdNm;

        @Schema(description = "응답코드", example = "0000")
        private String code;

        @Schema(description = "응답메시지")
        private String message;
    }

    @Schema(description = "결제수단별 혜택 1건")
    @Getter
    @Setter
    public static class StlmBnftInfo extends BaseVo {
        private static final long serialVersionUID = 1L;

        @Schema(description = "결제(충전)수단구분코드", example = "96")
        private String stlmGbcd;

        @Schema(description = "결제(충전)수단구분명", example = "퀵계좌이체")
        private String stlmGbcdNm;

        @Schema(description = "결제방식구분(PG 연동용)", example = "TRANSFER")
        private String payGbcd;

        @Schema(description = "즉시할인 안내문구", example = "결제 시 0.1% 즉시 할인")
        private String imdtDcCntn;

        @Schema(description = "추가적립 안내문구", example = "결제 시 2% 추가 적립")
        private String addAcmCntn;
    }
}
