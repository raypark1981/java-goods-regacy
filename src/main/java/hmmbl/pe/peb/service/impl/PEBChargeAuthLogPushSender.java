package hmmbl.pe.peb.service.impl;

import hmmbl.pe.peb.service.PEBChargeAuthPushSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 앱 푸시 발송 껍데기. 실제로는 보내지 않고 로그만 남긴다.
 * TODO 실제 앱 푸시 서버 호출로 교체 (이 클래스를 고치거나, {@link PEBChargeAuthPushSender} 구현을 새로 만들어 이 빈을 대체).
 */
@Component
public class PEBChargeAuthLogPushSender implements PEBChargeAuthPushSender {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeAuthLogPushSender.class);

    @Override
    public void send(String mcustNo, String authId, String pushMessage, String deepLink) throws Exception {
        logger.info("[가상 APP PUSH] mcustNo: {}, authId: {}, deepLink: {} -> {}", mcustNo, authId, deepLink, pushMessage);
    }
}
