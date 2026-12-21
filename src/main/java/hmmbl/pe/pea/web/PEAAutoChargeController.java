package hmmbl.pe.pea.web;

import hmmbl.pe.util.PELoginCustUtil;
import hmmbl.pe.pea.exception.AutoChargeException;
import hmmbl.pe.pea.service.PEAAutoChargeService;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.pea.vo.PEAAutoChargeVO;
import hmmbl.pe.pea.vo.PEAAutoChrgReqDtlVO;
import hmmbl.pe.pea.vo.PEAPntPriorityVO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import hmfrnt.web.ResultData;
import hmfrnt.web.BaseController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 자동충전 결제 Controller.
 */
@Tag(name = "자동충전 결제", description = "OTC 승인 서버 연동 자동충전 결제 API")
@Controller
@RequestMapping("/pe/pea")
@RequiredArgsConstructor
public class PEAAutoChargeController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEAAutoChargeController.class);

    private final PEAAutoChargeService peaAutoChargeService;

    // Next.js 프론트엔드 주소. authKey→빌링키 발급까지 마친 뒤 이 주소의 결과 화면으로 돌려보낸다.
    // TODO 배포 환경마다 도메인이 달라질 수 있어 나중에 application.properties/환경변수로 빼는 걸 추천.
    private static final String FRONTEND_TOSS_GATE_COMPLETE_URL = "http://localhost:3000/etc/toss-gate/complete";

    /**
     * 빌링 인증 완료 처리 (프론트엔드 직접 호출용 - 실험적 대안 경로).
     *
     * <p><b>왜 만들었나:</b> {@code billingAuthResultPage}(아래, {@code billingAuthResult.nhd})는
     * "브라우저 리다이렉트"로 결과를 알려주는 방식이라 Next.js 쪽에서 착지 페이지(result) →
     * 이 자바 리다이렉트 → 또 다른 착지 페이지(complete)를 거쳐야 했다. 대신 Next.js의 착지
     * 페이지가 axios로 이 API를 **직접 호출**해서 JSON으로 바로 결과를 받으면 페이지 이동 없이
     * 그 자리에서 끝낼 수 있다. 이건 CORS(`@CrossOrigin`)로 정상 허용되는 "데이터 요청"이라,
     * (redirect 방식에서 문제였던) cross-origin iframe의 top-frame navigation 제약과 무관하다.
     *
     * <p>로직은 {@link #issueBillingKey}와 완전히 동일하다 (같은 서비스 메서드 호출). 이름을
     * 분리하고 {@code billingAuthIssue.nhd}는 건드리지 않은 이유는, 그쪽이 다른 용도로도 쓰일 수
     * 있어 CORS를 얹는 등의 변경으로 영향 주고 싶지 않아서다.
     *
     * <p><b>실험적 경로 표시:</b> 이 방식이 잘 안 되면 Next.js {@code toss-gate/page.tsx}의
     * successUrl 착지 경로만 {@code /etc/toss-gate/result}로 되돌리면 바로 기존에 검증된
     * 리다이렉트 경유 방식({@code billingAuthResult.nhd} + result/complete 페이지)으로 복귀된다.
     * 그 기존 경로는 전부 그대로 남겨뒀다.
     */
    @Operation(summary = "빌링 인증 완료 처리(프론트 직접 호출)", description = "authKey/customerKey로 빌링키를 발급하고 결과를 JSON으로 바로 반환한다.")
    @RequestMapping(value = "/billingAuthComplete.nhd", method = RequestMethod.POST)
    @ResponseBody
    @CrossOrigin(origins = "http://localhost:3000")
    public ResultData<PEAAutoChargeResVO> billingAuthComplete(@RequestBody PEAAutoChargeReq.BillingAuthIssue reqVO, HttpServletRequest request) {
        // 회원번호는 요청이 아니라 로그인 정보(세션)에서 받는다. 요청 본문의 mcustNo 는 덮어쓴다.
        reqVO.setMcustNo(PELoginCustUtil.getMcustNo());
        try {
            PEAAutoChargeResVO resVO = peaAutoChargeService.issueBillingKey(reqVO, request);
            logger.info("빌링키 발급 성공(프론트 직접 호출) - mcustNo: {}", resVO.getMcustNo());
            return ResultData.success(resVO);
        } catch (Exception e) {
            logger.error("빌링키 발급 실패(프론트 직접 호출) - authKey: {}, customerKey: {}",
                    reqVO.getAuthKey(), reqVO.getCustomerKey(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 빌링키 발급 및 저장. 토스 인증 완료 후 authKey + customerKey로 billingKey를 발급받아 DB에 저장한다. */
    @Operation(summary = "빌링키 발급", description = "토스 계좌 인증 완료 후 billingKey를 발급받아 저장한다.")
    @RequestMapping(value = "/billingAuthIssue.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> issueBillingKey(@RequestBody PEAAutoChargeReq.BillingAuthIssue reqVO, HttpServletRequest request) throws Exception {
        return ResultData.success(peaAutoChargeService.issueBillingKey(reqVO, request));
    }

    /** 자동충전 결제 요청. 토스 결제 실패 시 OTC 승인 서버에는 FAIL 응답으로 내려주고 종료한다. */
    @Operation(summary = "자동충전 결제", description = "등록된 빌링키로 토스 자동충전 결제를 요청한다.")
    @RequestMapping(value = "/autoCharge.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> requestAutoCharge(@RequestBody PEAAutoChargeReq.Charge reqVO) {
        // 회사: 세션(로그인 정보)의 mcustNo/이름/이메일로 reqVO 를 채운 뒤 서비스를 호출한다.
        // 스켈레톤엔 세션이 없어 mcustNo 는 요청값을 쓰고, customerEmail/customerName 은 세션에서 채워진 것으로 가정한다
        // (@JsonIgnore 라 요청 JSON 으로는 받지 않음).
        try {
            /* 여기 세션  받는 걸 만들고 , 가정 */
            return ResultData.success(peaAutoChargeService.requestAutoCharge(reqVO));
        } catch (AutoChargeException e) {
            logger.error("자동충전 결제 실패 - mcustNo: {}, code: {}", reqVO.getMcustNo(), e.getErrCd(), e);
            return ResultData.fail(e.getErrCd(), e.getMessage());
        } catch (Exception e) {
            logger.error("자동충전 결제 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /**
     * POS 승인 서버(C)용 자동충전 결제. 충전금액은 파라미터가 아니라 난수 결제KEY로 DB 에서 조회한다.
     * 충전 대상 조회(selectAutoChrgTargetInfo)로 요청 VO(Charge)를 채운 뒤 기존 requestAutoCharge 를 호출한다. 실패 시 FAIL 응답.
     */
    @Operation(summary = "자동충전 결제 호출 POS용", description = "C 승인 서버가 저장한 난수 결제KEY로 충전 대상 정보를 조회해 기존 자동충전 결제를 호출한다.")
    @RequestMapping(value = "/autoChargePos.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> requestAutoChargeWithRandomNum(@RequestBody PEAAutoChargeReq.ChargeRanNum reqVO) {
        try {
            PEAAutoChargeReq.Charge chargeVO = peaAutoChargeService.selectAutoChrgTargetInfo(reqVO);
            return ResultData.success(peaAutoChargeService.requestAutoCharge(chargeVO));
        } catch (AutoChargeException e) {
            logger.error("자동충전(POS) 결제 실패 - mcustNo: {}, code: {}", reqVO.getMcustNo(), e.getErrCd(), e);
            return ResultData.fail(e.getErrCd(), e.getMessage());
        } catch (Exception e) {
            logger.error("자동충전(POS) 결제 실패 - mcustNo: {}", reqVO == null ? null : reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 자동충전 결제 취소 요청. 포인트 충전 실패 시 토스 결제 취소를 처리한다. */
    @Operation(summary = "자동충전 결제 취소", description = "포인트 충전 실패 등 보상 처리 시 토스 결제 취소를 요청한다.")
    @RequestMapping(value = "/autoChargeCancel.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> cancelAutoCharge(@RequestBody PEAAutoChargeReq.Cancel reqVO) {
        try {
            PEAAutoChargeResVO resVO = peaAutoChargeService.cancelAutoCharge(reqVO);
            return ResultData.success(resVO);
        } catch (Exception e) {
            logger.error("자동충전 결제 취소 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /**
     * POS 승인 서버(C)용 자동충전 사용취소. C 가 원 충전(10)과 같은 결제KEY 로 사용취소(40) 행을 만들어 호출한다.
     * 서비스가 결제KEY 로 원 충전을 조회해 취소(토스 → 나이스)하고 결과를 사용취소(40) 행에 갱신한다. 컨트롤러는 서비스 한 번만 호출.
     */
    @Operation(summary = "자동충전 사용취소 호출 POS용", description = "C 승인 서버가 만든 사용취소(40) 행의 난수 결제KEY로 원 충전을 찾아 토스 → 나이스 순으로 취소하고 결과를 난수 테이블에 남긴다.")
    @RequestMapping(value = "/autoChargeCancelPos.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> cancelAutoChargeWithRandomNum(@RequestBody PEAAutoChargeReq.CancelRanNum reqVO) {
        try {
            return ResultData.success(peaAutoChargeService.cancelAutoChargeWithRandomNum(reqVO));
        } catch (Exception e) {
            logger.error("자동충전(POS) 사용취소 실패 - stlmKey: {}, mcustNo: {}",
                    reqVO == null ? null : reqVO.getStlmKey(), reqVO == null ? null : reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 자동충전 설정 조회. */
    @Operation(summary = "자동충전 설정 조회", description = "고객의 자동충전 설정(사용여부, 1/2순위 계좌)을 조회한다.")
    @RequestMapping(value = "/autoChargeInquiry.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChrgReqDtlVO> getAutoChrgSetting(@RequestBody PEAAutoChargeReq.AutoChrgInquiry reqVO) {
        // 회원번호는 요청이 아니라 로그인 정보(세션)에서 받는다. 요청 본문의 mcustNo 는 덮어쓴다.
        reqVO.setMcustNo(PELoginCustUtil.getMcustNo());
        try {
            return ResultData.success(peaAutoChargeService.getAutoChrgSetting(reqVO));
        } catch (Exception e) {
            logger.error("자동충전 설정 조회 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 자동충전 설정. */
    @Operation(summary = "자동충전 설정", description = "고객의 자동충전을 활성화하고 1/2순위 계좌를 등록한다.")
    @RequestMapping(value = "/autoChargeSet.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChrgReqDtlVO> setAutoCharge(@RequestBody PEAAutoChargeReq.AutoChrgSet reqVO, HttpServletRequest request) {
        try {
            return ResultData.success(peaAutoChargeService.setAutoCharge(reqVO, request));
        } catch (Exception e) {
            logger.error("자동충전 설정 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 자동충전 설정 해제. */
    @Operation(summary = "자동충전 설정 해제", description = "고객의 자동충전을 비활성화한다 (1/2순위 계좌는 유지).")
    @RequestMapping(value = "/autoChargeUnset.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChrgReqDtlVO> unsetAutoCharge(@RequestBody PEAAutoChargeReq.AutoChrgUnset reqVO, HttpServletRequest request) {
        try {
            return ResultData.success(peaAutoChargeService.unsetAutoCharge(reqVO, request));
        } catch (Exception e) {
            logger.error("자동충전 설정 해제 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 예약충전 목록 조회. */
    @Operation(summary = "예약충전 목록", description = "고객의 예약충전 신청 내역 목록을 조회한다.")
    @RequestMapping(value = "/rsvChargeList.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEARsvChrgReqDtlVO>> getRsvChrgList(@RequestBody PEAAutoChargeReq.RsvChrgInquiry reqVO) {
        try {
            return ResultData.success(peaAutoChargeService.getRsvChrgList(reqVO));
        } catch (Exception e) {
            logger.error("예약충전 목록 조회 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 예약충전 설정. */
    @Operation(summary = "예약충전 설정", description = "예약충전을 신규 등록한다.")
    @RequestMapping(value = "/rsvChargeSet.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEARsvChrgReqDtlVO>> setRsvCharge(@RequestBody PEAAutoChargeReq.RsvChrgSet reqVO, HttpServletRequest request) {
        try {
            return ResultData.success(peaAutoChargeService.setRsvCharge(reqVO, request));
        } catch (Exception e) {
            logger.error("예약충전 설정 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 예약충전 설정 해제. */
    @Operation(summary = "예약충전 설정 해제", description = "reqSeq에 해당하는 예약충전 건을 해제(삭제)한다.")
    @RequestMapping(value = "/rsvChargeUnset.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEARsvChrgReqDtlVO>> unsetRsvCharge(@RequestBody PEAAutoChargeReq.RsvChrgUnset reqVO, HttpServletRequest request) {
        try {
            return ResultData.success(peaAutoChargeService.unsetRsvCharge(reqVO, request));
        } catch (Exception e) {
            logger.error("예약충전 설정 해제 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 포인트 사용 우선순위 조회. */
    @Operation(summary = "포인트 우선순위 조회", description = "포인트유형(일반/충전) 선택지와 고객의 현재 선택값을 조회한다.")
    @RequestMapping(value = "/pntPriorityInquiry.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEAPntPriorityVO>> getPntPriorityList(@RequestBody PEAAutoChargeReq.PntPriorityInquiry reqVO) {
        try {
            ResultData<List<PEAPntPriorityVO>> result = ResultData.success(peaAutoChargeService.getPntPriorityList(reqVO));
            return result;
        } catch (Exception e) {
            logger.error("포인트 우선순위 조회 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            ResultData<List<PEAPntPriorityVO>> result = ResultData.fail(e.getMessage());
            return result;
        }
    }

    /** 포인트 사용 우선순위 설정. */
    @Operation(summary = "포인트 우선순위 설정", description = "고객의 포인트 사용 우선순위(일반/충전)를 변경한다.")
    @RequestMapping(value = "/pntPrioritySet.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEAPntPriorityVO>> setPntPriority(@RequestBody PEAAutoChargeReq.PntPrioritySet reqVO, HttpServletRequest request) {
        try {
            ResultData<List<PEAPntPriorityVO>> result = ResultData.success(peaAutoChargeService.setPntPriority(reqVO, request));
            return result;
        } catch (Exception e) {
            logger.error("포인트 우선순위 설정 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            ResultData<List<PEAPntPriorityVO>> result = ResultData.fail(e.getMessage());
            return result;
        }
    }

    /** 등록계좌 목록 조회. */
    @Operation(summary = "등록계좌 목록", description = "고객이 등록한 자동충전용 계좌 목록을 조회한다.")
    @RequestMapping(value = "/chrgAcntList.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEAAutoChargeVO>> getChrgAcntList(@RequestBody PEAAutoChargeReq.ChrgAcntInquiry reqVO) {
        try {
            ResultData<List<PEAAutoChargeVO>> result = ResultData.success(peaAutoChargeService.getChrgAcntList(reqVO));
            return result;
        } catch (Exception e) {
            logger.error("등록계좌 목록 조회 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            ResultData<List<PEAAutoChargeVO>> result = ResultData.fail(e.getMessage());
            return result;
        }
    }

    /** 등록계좌 삭제. */
    @Operation(summary = "등록계좌 삭제", description = "충전계좌를 삭제한다(토스 빌링키 삭제 후 DEL_YN=Y 논리 삭제 + BILL_KEY NULL). 자동충전/예약충전에 사용 중인 계좌는 삭제할 수 없다. 삭제 후 갱신된 목록을 반환한다.")
    @RequestMapping(value = "/chrgAcntDelete.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<List<PEAAutoChargeVO>> deleteChrgAcnt(@RequestBody PEAAutoChargeReq.ChrgAcntDelete reqVO) {
        try {
            return ResultData.success(peaAutoChargeService.deleteChrgAcnt(reqVO));
        } catch (Exception e) {
            logger.error("등록계좌 삭제 실패 - mcustNo: {}, acntSeq: {}", reqVO.getMcustNo(), reqVO.getAcntSeq(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 빌링 인증창 테스트 버튼 화면. */
    @RequestMapping(value = "/billingAuthPage.nhd", method = RequestMethod.GET)
    public String billingAuthPage() {
        return "pe/pea/billingAuth";
    }

    /**
     * 빌링 인증 결과 수신. successUrl로 돌아온 authKey를 그 자리에서 바로 빌링키 발급에 소진하고,
     * 결과를 프론트엔드(Next.js) {@code /etc/toss-gate/complete} 화면으로 리다이렉트해서 알려준다.
     *
     * <p>2026-09 변경: 원래는 이 컨트롤러가 직접 {@code pe/pea/billingAuthResult} JSP를 그려서
     * 보여줬는데, 프론트가 Next.js로 옮겨가면서 그 화면도 프론트 쪽으로 옮겼다. 빌링키 자체는
     * 민감정보라 URL에 실어보내지 않고, 성공/실패 여부와 최소한의 정보(mcustNo, 실패 메시지)만
     * 쿼리 파라미터로 넘긴다. 실제 등록된 계좌/카드 정보는 프론트가 별도 인증된 조회 API
     * ({@code chrgAcntList.nhd} 등)로 다시 조회해서 보여주는 걸 권장한다.
     */
    @RequestMapping(value = "/billingAuthResult.nhd", method = RequestMethod.GET)
    public String billingAuthResultPage(
            @RequestParam(required = false) String authKey,
            @RequestParam(required = false) String customerKey,
            @RequestParam(required = false) String message,
            // 예약충전 화면에서 등록하는 경우 Y (successUrl 에 붙여서 넘긴다). 자동충전 1/2순위를 밀어내지 않고 계좌만 등록한다.
            @RequestParam(required = false) String rsvChrgYn,
            HttpServletRequest request) {

        if (authKey == null || customerKey == null) {
            logger.warn("빌링 인증 실패로 수신 - message: {}", message);
            return redirect(FRONTEND_TOSS_GATE_COMPLETE_URL
                    + "?status=fail&message=" + encodeQueryValue("인증 실패: " + message));
        }

        // 회원번호는 로그인 정보(세션)에서 받는다. (테스트 서버는 PELoginCustUtil 의 고정값)
        String mcustNo = PELoginCustUtil.getMcustNo();

        PEAAutoChargeReq.BillingAuthIssue reqVO = new PEAAutoChargeReq.BillingAuthIssue();
        reqVO.setAuthKey(authKey);
        reqVO.setCustomerKey(customerKey);
        reqVO.setMcustNo(mcustNo);
        // billingAuth.jsp가 토스 SDK를 method: "TRANSFER"로 고정 호출하고 있어 동일하게 맞춤.
        reqVO.setPayMethod("TRANSFER");
        reqVO.setRsvChrgYn(rsvChrgYn);

        try {
            PEAAutoChargeResVO resVO = peaAutoChargeService.issueBillingKey(reqVO, request);
            logger.info("빌링키 발급 성공 - mcustNo: {}", resVO.getMcustNo());
            return redirect(FRONTEND_TOSS_GATE_COMPLETE_URL
                    + "?status=success&mcustNo=" + encodeQueryValue(resVO.getMcustNo()));
        } catch (Exception e) {
            logger.error("빌링키 발급 실패 - authKey: {}, customerKey: {}", authKey, customerKey, e);
            return redirect(FRONTEND_TOSS_GATE_COMPLETE_URL
                    + "?status=fail&message=" + encodeQueryValue("빌링키 발급 실패: " + e.getMessage()));
        }
    }

    /** 리다이렉트 URL 쿼리 파라미터 값을 안전하게 인코딩한다 (한글/특수문자 대비). */
    private String encodeQueryValue(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** 자동충전 결제 테스트 화면. */
    @RequestMapping(value = "/autoChargeTest.nhd", method = RequestMethod.GET)
    public String autoChargeTestPage() {
        return "pe/pea/autoChargeTest";
    }
}
