package hmmbl.pe.peb.service;

import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import hmmbl.pe.peb.vo.PEBChargeAuthReq;
import hmmbl.pe.peb.vo.PEBChargeAuthResVO;

/**
 * 충전 인증(앱 푸시 / QR) 서비스.
 * 포인트 충전하기 화면에서 [충전하기]를 누르면 앱 푸시를 보내고 "H.Point 앱 알림 또는 QR 스캔으로 인증" 화면을 띄운다.
 * 인증이 끝났는지는 인증 시작 후 3분 안에 간편인증 이력(CU_SIMP_CERT_HIS)이 생겼는지로 판단한다.
 */
public interface PEBChargeAuthService {

    /** 충전 인증 요청을 저장하고 앱 푸시를 발송한다. */
    PEBChargeAuthResVO.Push requestAuthPush(PEBChargeAuthReq.AuthPush reqVO) throws Exception;

    /**
     * [인증 다시 보내기]. 이전 인증 요청번호(authId)만 받아서, Redis 에 저장된 금액/계좌순번으로 인증 요청을 새로 만들고 앱 푸시를 다시 보낸다.
     * 새 인증 요청번호가 만들어지면 이전 요청은 지운다. 이전 요청이 이미 Redis 에서 지워졌다면(만료 후 여유 시간도 지남)
     * 금액/계좌를 알 수 없으므로 새로 만들지 않고 status=EXPIRED 만 돌려준다. (화면은 충전하기 화면으로 돌아가 처음부터 다시 진행)
     *
     * @param mcustNo 로그인한 회원번호(세션). Redis 에 저장된 회원번호와 다르면 남의 요청이라 거부한다.
     */
    PEBChargeAuthResVO.Push resendAuthPush(String mcustNo, String authId) throws Exception;

    /** 충전 인증 상태를 조회한다. 화면이 2초 간격으로 폴링한다. */
    PEBChargeAuthResVO.Status getAuthStatus(String authId) throws Exception;

    /** [테스트용] 앱 인증 없이 승인된 것으로 처리한다. */
    PEBChargeAuthResVO.Status approveAuthForTest(String authId) throws Exception;

    /**
     * 인증이 끝난(APPROVED) 요청으로 충전을 실행하고 승인원장번호를 돌려준다.
     * 같은 인증 요청번호로 여러 번 불러도 충전은 한 번만 되고, 이미 끝났다면 같은 승인원장번호를 다시 돌려준다.
     */
    PEBChargeAuthResVO.Charge executeCharge(String authId) throws Exception;

    /**
     * 인증이 끝난(APPROVED) 요청의 금액/계좌순번을 Redis 에서 읽어 토스 자동충전 결제(PEAAutoChargeService.requestAutoCharge)를 실행한다.
     * 결제에 쓰는 금액(chrgAmt)과 계좌순번(acntSeq)은 요청이 아니라 인증 요청 때 Redis 에 저장해 둔 값이다.
     * 같은 인증 요청번호로 여러 번 불러도 결제는 한 번만 되고, 이미 끝났다면 같은 결과를 다시 돌려준다.
     *
     * @param mcustNo 로그인한 회원번호(세션). Redis 에 저장된 회원번호와 다르면 남의 인증 요청이라 거부한다.
     */
    PEAAutoChargeResVO executeAutoCharge(String mcustNo, String authId) throws Exception;

    /** 승인원장번호로 충전 결과(충전된 포인트, 충전 전/후 포인트)를 조회한다. 충전 완료 화면용. */
    PEBChargeAuthResVO.ChargeResult getChargeResult(String mcustNo, String aprvlLedgNo) throws Exception;
}
