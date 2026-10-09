package hmmbl.pe.pea.service;

import hmmbl.pe.pea.vo.PEAPtcoOrderSheetReq;
import hmmbl.pe.pea.vo.PEAPtcoOrderSheetResVO;

public interface PEAPtcoOrderSheetService {

    /**
     * 참여사(제휴사) 주문서에 필요한 연동정보를 조회한다.
     * 가용포인트, 자동충전 ON/OFF, 연동계좌(1순위 계좌)는 DB에서 조회하고, 캠페인 배너는 아직 하드코딩이다.
     */
    PEAPtcoOrderSheetResVO.Info getOrderSheetInfo(PEAPtcoOrderSheetReq.Info reqVO) throws Exception;
}
