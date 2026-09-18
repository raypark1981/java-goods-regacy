package hmmbl.pe.peb.service;

import hmmbl.pe.peb.vo.PEBChargeResVO;

public interface PEBChargeService {

    /**
     * 충전방법 화면(결제 충전하기 카드) 초기 로딩에 필요한 데이터를 조회한다.
     *
     * @param deviceType 접속 디바이스 구분 (pc/mobile). 배너·clientKey 등이 디바이스별로 다를 수 있어 받음.
     */
    PEBChargeResVO.ChargeWebInfoRes getChargeWebInfo(String deviceType);
}
