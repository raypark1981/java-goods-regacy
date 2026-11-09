package hmmbl.pe.peb.service;

/**
 * 충전 인증 앱 푸시 발송 자리(껍데기). 실제 앱 푸시 서버 호출은 이 인터페이스의 구현에서 채운다.
 * 기본 구현({@code PEBChargeAuthLogPushSender})은 로그만 남긴다.
 */
public interface PEBChargeAuthPushSender {

    /**
     * 앱 푸시를 보낸다.
     *
     * @param mcustNo     푸시를 받을 고객번호
     * @param authId      인증 요청번호
     * @param pushMessage 푸시에 보여줄 문구
     * @param deepLink    푸시를 눌렀을 때 앱이 열 딥링크 (앱 인증 화면)
     */
    void send(String mcustNo, String authId, String pushMessage, String deepLink) throws Exception;
}
