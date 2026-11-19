package hmmbl.pe.pea.service;

import hmmbl.pe.pea.TossChargeFailReason;

/**
 * 자동충전 실패 알림톡 발송 자리(껍데기). 실제 알림톡 서버 호출은 이 인터페이스의 구현에서 채운다.
 * 기본 구현({@code PEAAutoChargeLogAlimtalkSender})은 로그만 남긴다.
 */
public interface PEAAutoChargeAlimtalkSender {

    /**
     * 자동충전 실패 알림톡을 보낸다.
     *
     * @param mcustNo   알림톡을 받을 고객번호
     * @param reason    실패 사유 (토스 에러 code 와 매칭된 값)
     * @param chargeAmt 충전하려던 금액
     */
    void sendAutoChargeFail(String mcustNo, TossChargeFailReason reason, int chargeAmt) throws Exception;
}
