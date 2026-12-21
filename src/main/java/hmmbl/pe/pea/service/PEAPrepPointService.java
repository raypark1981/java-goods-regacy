package hmmbl.pe.pea.service;

import hmmbl.pe.pea.vo.PEAPrepPointReq;
import hmmbl.pe.pea.vo.PEAPrepPointResVO;

public interface PEAPrepPointService {

    /** 충전 취소 완료 여부 조회. 충전(적립) 내역이 없으면 예외. */
    PEAPrepPointResVO.CnclInquiry selectChrgCnclYn(PEAPrepPointReq.CnclInquiry reqVO) throws Exception;
}
