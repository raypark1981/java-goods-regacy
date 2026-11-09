package hmmbl.pe.peb.service;

import hmmbl.pe.peb.vo.PEBChargeInitResVO;

public interface PEBChargeInitService {

    /**
     * 충전 화면(/pay/rechargePay)이 처음 열릴 때 필요한 설정값을 한 번에 조회한다.
     *
     * @param mcustNo 통합회원번호
     */
    PEBChargeInitResVO.Init getChargeInit(String mcustNo);
}
