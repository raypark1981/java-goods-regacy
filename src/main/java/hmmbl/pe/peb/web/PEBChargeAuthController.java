package hmmbl.pe.peb.web;

import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.util.PELoginCustUtil;
import hmfrnt.web.BaseController;
import hmfrnt.web.ResultData;
import hmmbl.pe.peb.service.PEBChargeAuthService;
import hmmbl.pe.peb.vo.PEBChargeAuthReq;
import hmmbl.pe.peb.vo.PEBChargeAuthResVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * 충전 인증(앱 푸시 / QR) Controller.
 *
 * <p><b>왜 만들었나:</b> H.Point 충전 화면(nextjs-approuter 의 {@code /pay/rechargePay})에서 [충전하기]를 누르면
 * 앱 푸시를 보내고 동시에 "H.Point 앱 알림 또는 QR 스캔으로 인증을 진행해주세요" 화면({@code /pay/rechargeAuth})을 띄운다.
 * 그 화면은 인증이 끝났는지 2초 간격으로 폴링한다. 그 두 동작에 필요한 API다.
 *
 * <ol>
 *   <li>{@code chargeAuthPush.nhd}  - 인증 요청 저장(Redis 자리) + 앱 푸시 발송(껍데기)</li>
 *   <li>{@code chargeAuthResend.nhd} - [인증 다시 보내기]. 이전 authId 만 받아 Redis 의 금액/계좌순번으로 새 인증 요청 + 푸시 재발송</li>
 *   <li>{@code chargeAuthStatus.nhd} - 인증 상태 폴링 (PENDING / APPROVED / EXPIRED).
 *       인증 시작 후 3분 안에 CU_SIMP_CERT_HIS 에 이 고객의 간편인증 row가 생겼으면 APPROVED</li>
 *   <li>{@code chargeByAuth.nhd} - 인증이 끝난 요청의 Redis 금액/계좌순번으로 토스 자동충전 결제</li>
 *   <li>{@code chargeAuthApproveTest.nhd} - [테스트용] 앱 인증 없이 승인 처리. 운영 배포 금지</li>
 * </ol>
 *
 * <p>로컬 Next.js 개발서버(http://localhost:3000)가 바로 호출할 수 있게 {@link CrossOrigin}을 열어뒀다.
 * 프로토타입 전용이므로 그대로 운영에 배포하지 않는다.
 */
@Tag(name = "충전 인증", description = "충전하기 → 앱 푸시/QR 인증 화면용 API")
@Controller
@RequestMapping("/pe/peb")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:3000")
public class PEBChargeAuthController extends BaseController {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeAuthController.class);

    private final PEBChargeAuthService pebChargeAuthService;

    /** 충전 인증 요청 + 앱 푸시 가상 발송. */
    @Operation(summary = "충전 인증 요청(앱 푸시 발송)", description = "인증 요청번호(authId)를 만들어 저장하고 앱 푸시를 발송한다. 응답의 authId로 상태를 폴링한다.")
    @RequestMapping(value = "/chargeAuthPush.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.Push> requestAuthPush(@RequestBody PEBChargeAuthReq.AuthPush reqVO) {
        // 회원번호는 요청이 아니라 로그인 정보(세션)에서 받는다. 요청 본문의 mcustNo 는 덮어쓴다.
        reqVO.setMcustNo(PELoginCustUtil.getMcustNo());
        try {
            return ResultData.success(pebChargeAuthService.requestAuthPush(reqVO));
        } catch (Exception e) {
            logger.error("충전 인증 요청 실패 - mcustNo: {}", reqVO.getMcustNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 인증 다시 보내기. 이전 인증 요청번호만 받고, 금액/계좌순번은 Redis 에 저장된 값을 쓴다. */
    @Operation(summary = "충전 인증 다시 보내기", description = "이전 인증 요청번호(authId)만 받아 Redis 의 금액/계좌순번으로 인증 요청을 새로 만들고 앱 푸시를 다시 보낸다. 이전 요청이 이미 지워졌으면 status=EXPIRED 만 돌려주니 충전하기 화면에서 처음부터 다시 진행한다.")
    @RequestMapping(value = "/chargeAuthResend.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.Push> resendAuthPush(@RequestBody PEBChargeAuthReq.AuthId reqVO) {
        try {
            // 회원번호는 로그인 정보(세션)에서 받는다. Redis 에 저장된 회원번호와 다르면 서비스가 거부한다.
            return ResultData.success(pebChargeAuthService.resendAuthPush(PELoginCustUtil.getMcustNo(), reqVO.getAuthId()));
        } catch (Exception e) {
            logger.error("충전 인증 다시 보내기 실패 - authId: {}", reqVO.getAuthId(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 충전 인증 상태 조회(폴링). */
    @Operation(summary = "충전 인증 상태 조회", description = "PENDING(앱 인증 대기) / APPROVED(인증 완료) / EXPIRED(시간 만료)와 남은 시간(초)을 반환한다.")
    @RequestMapping(value = "/chargeAuthStatus.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.Status> getAuthStatus(@RequestBody PEBChargeAuthReq.AuthId reqVO) {
        try {
            return ResultData.success(pebChargeAuthService.getAuthStatus(reqVO.getAuthId()));
        } catch (Exception e) {
            logger.error("충전 인증 상태 조회 실패 - authId: {}", reqVO.getAuthId(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** [테스트용] 앱에서 인증을 승인한 것처럼 처리. */
    @Operation(summary = "[테스트용] 충전 인증 승인", description = "앱 인증 없이 승인된 것으로 처리한다. 개발 전용.")
    @RequestMapping(value = "/chargeAuthApproveTest.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.Status> approveAuthForTest(@RequestBody PEBChargeAuthReq.AuthId reqVO) {
        try {
            return ResultData.success(pebChargeAuthService.approveAuthForTest(reqVO.getAuthId()));
        } catch (Exception e) {
            logger.error("충전 인증 승인(테스트) 실패 - authId: {}", reqVO.getAuthId(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 인증이 끝난 요청으로 충전 실행. 응답의 승인원장번호로 충전 완료 화면이 충전 전/후 포인트를 조회한다. */
    @Operation(summary = "충전 실행", description = "인증이 완료(APPROVED)된 요청으로 충전하고 승인원장번호를 반환한다. 같은 요청번호로 다시 불러도 충전은 한 번만 된다.")
    @RequestMapping(value = "/chargeExecute.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.Charge> executeCharge(@RequestBody PEBChargeAuthReq.AuthId reqVO) {
        try {
            return ResultData.success(pebChargeAuthService.executeCharge(reqVO.getAuthId()));
        } catch (Exception e) {
            logger.error("충전 실행 실패 - authId: {}", reqVO.getAuthId(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /**
     * 인증이 끝난 요청으로 토스 자동충전 결제. 금액/계좌순번은 요청이 아니라 인증 요청 때 Redis 에 저장한 값을 쓴다.
     * ({@code /pe/pea/autoCharge.nhd} 는 금액/계좌순번을 요청으로 받는 기존 API 라 그대로 두고, 이 API 는 authId 만 받는다)
     */
    @Operation(summary = "충전 결제(Redis 값 기준)", description = "인증이 완료(APPROVED)된 요청번호(authId)만 받아, Redis 에 저장된 금액/계좌순번으로 토스 자동충전 결제를 한다. 같은 요청번호로 다시 불러도 결제는 한 번만 된다.")
    @RequestMapping(value = "/chargeByAuth.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEAAutoChargeResVO> chargeByAuth(@RequestBody PEBChargeAuthReq.AuthId reqVO) {
        try {
            // 회원번호는 로그인 정보(세션)에서 받는다. Redis 에 저장된 회원번호와 다르면 서비스가 거부한다.
            return ResultData.success(pebChargeAuthService.executeAutoCharge(PELoginCustUtil.getMcustNo(), reqVO.getAuthId()));
        } catch (Exception e) {
            logger.error("충전 결제(Redis 값 기준) 실패 - authId: {}", reqVO.getAuthId(), e);
            return ResultData.fail(e.getMessage());
        }
    }

    /** 충전 완료 화면용: 승인원장번호로 충전된 포인트와 충전 전/후 포인트 조회. */
    @Operation(summary = "충전 결과 조회", description = "승인원장번호로 충전된 포인트, 충전 전/후 포인트를 반환한다.")
    @RequestMapping(value = "/chargeResult.nhd", method = RequestMethod.POST)
    @ResponseBody
    public ResultData<PEBChargeAuthResVO.ChargeResult> getChargeResult(@RequestBody PEBChargeAuthReq.ChargeResult reqVO) {
        try {
            // 회원번호는 로그인 정보(세션)에서 받는다. 요청 본문의 mcustNo 는 쓰지 않는다. (남의 승인원장번호 조회 방지는 서비스에서 회원번호로 한정)
            return ResultData.success(pebChargeAuthService.getChargeResult(PELoginCustUtil.getMcustNo(), reqVO.getAprvlLedgNo()));
        } catch (Exception e) {
            logger.error("충전 결과 조회 실패 - aprvlLedgNo: {}", reqVO.getAprvlLedgNo(), e);
            return ResultData.fail(e.getMessage());
        }
    }
}
