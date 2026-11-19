package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.TossChargeFailReason;
import hmmbl.pe.pea.service.PEAAutoChargeAlimtalkSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * 자동충전 실패 알림톡 발송 껍데기. 실제로는 보내지 않고 보낼 문구를 로그로만 남긴다.
 * TODO 실제 알림톡 서버 호출(템플릿 코드 포함)로 교체 (이 클래스를 고치거나, {@link PEAAutoChargeAlimtalkSender} 구현을 새로 만들어 이 빈을 대체).
 */
@Component
public class PEAAutoChargeLogAlimtalkSender implements PEAAutoChargeAlimtalkSender {

    private static final Logger logger = LoggerFactory.getLogger(PEAAutoChargeLogAlimtalkSender.class);

    @Override
    public void sendAutoChargeFail(String mcustNo, TossChargeFailReason reason, int chargeAmt) throws Exception {
        logger.info("[가상 알림톡] mcustNo: {} -> {}", mcustNo, buildMessage(reason, chargeAmt));
    }

    /** 알림톡 본문. TODO 기획서 템플릿 문구로 교체. */
    String buildMessage(TossChargeFailReason reason, int chargeAmt) {
        String amount = NumberFormat.getNumberInstance(Locale.KOREA).format(chargeAmt);
        return "[H.Point] 자동충전에 실패했습니다.\n충전금액: " + amount + "원\n실패사유: " + reason.getLabel();
    }
}
