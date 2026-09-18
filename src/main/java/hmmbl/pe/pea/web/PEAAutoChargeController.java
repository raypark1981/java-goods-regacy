package hmmbl.pe.pea.web;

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
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.servlet.http.HttpServletRequest;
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
        try {
            return ResultData.success(peaAutoChargeService.requestAutoCharge(reqVO));
        } catch (Exception e) {
            logger.error("자동충전 결제 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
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

    /** 자동충전 설정 조회. */
    @Operation(summary = "자동충전 설정 조회", description = "고객의 자동충전 설정(사용여부, 1/2순위 계좌)을 조회한다.")
    @RequestMapping(value = "/autoChargeInquiry.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChrgReqDtlVO> getAutoChrgSetting(@RequestBody PEAAutoChargeReq.AutoChrgInquiry reqVO) {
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
    @Operation(summary = "등록계좌 삭제", description = "충전계좌를 삭제한다. 자동충전/예약충전에 사용 중인 계좌는 삭제할 수 없다. 삭제 후 갱신된 목록을 반환한다.")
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

    /** 빌링 인증 결과 수신 화면. successUrl로 돌아온 authKey를 그 자리에서 바로 빌링키 발급에 소진한다. */
    @RequestMapping(value = "/billingAuthResult.nhd", method = RequestMethod.GET)
    public String billingAuthResultPage(
            @RequestParam(required = false) String authKey,
            @RequestParam(required = false) String customerKey,
            @RequestParam(required = false) String message,
            Model model,
            HttpServletRequest request) {

        if (authKey == null || customerKey == null) {
            model.addAttribute("issueMessage", "인증 실패: " + message);
            return "pe/pea/billingAuthResult";
        }

        // TODO 나중에 세션정보(로그인 회원번호)에서 받아야 함. 현재는 테스트용 고정값.
        String mcustNo = "TEST0001";

        PEAAutoChargeReq.BillingAuthIssue reqVO = new PEAAutoChargeReq.BillingAuthIssue();
        reqVO.setAuthKey(authKey);
        reqVO.setCustomerKey(customerKey);
        reqVO.setMcustNo(mcustNo);
        // billingAuth.jsp가 토스 SDK를 method: "TRANSFER"로 고정 호출하고 있어 동일하게 맞춤.
        reqVO.setPayMethod("TRANSFER");

        try {
            PEAAutoChargeResVO resVO = peaAutoChargeService.issueBillingKey(reqVO, request);
            model.addAttribute("issueMessage", "빌링키 발급 성공 - mcustNo: " + resVO.getMcustNo());
            model.addAttribute("mcustNo", resVO.getMcustNo());
        } catch (Exception e) {
            model.addAttribute("issueMessage", "빌링키 발급 실패: " + e.getMessage());
        }

        return "pe/pea/billingAuthResult";
    }

    /** 자동충전 결제 테스트 화면. */
    @RequestMapping(value = "/autoChargeTest.nhd", method = RequestMethod.GET)
    public String autoChargeTestPage() {
        return "pe/pea/autoChargeTest";
    }
}
