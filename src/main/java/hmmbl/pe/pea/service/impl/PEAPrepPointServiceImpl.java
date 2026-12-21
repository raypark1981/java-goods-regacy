package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.PEAPrepPointService;
import hmmbl.pe.pea.service.dao.PEAPrepPointDAO;
import hmmbl.pe.pea.vo.PEAPrepPointReq;
import hmmbl.pe.pea.vo.PEAPrepPointResVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PEAPrepPointServiceImpl implements PEAPrepPointService {

    private static final Logger logger = LoggerFactory.getLogger(PEAPrepPointServiceImpl.class);

    private final PEAPrepPointDAO peaPrepPointDAO;

    @Override
    public PEAPrepPointResVO.CnclInquiry selectChrgCnclYn(PEAPrepPointReq.CnclInquiry reqVO) throws Exception {
        if (reqVO == null || isBlank(reqVO.getMcustNo()) || isBlank(reqVO.getAlcoChrgAprvlNo())) {
            throw new IllegalArgumentException("회원번호와 충전승인번호는 필수입니다.");
        }
        String alcoChrgAprvlNo = reqVO.getAlcoChrgAprvlNo().trim();

        String cnclYn = peaPrepPointDAO.selectChrgCnclYn(reqVO.getMcustNo(), alcoChrgAprvlNo);
        if (cnclYn == null) {
            // 적립(10) 행이 없다 = 승인번호가 틀렸거나(취소 승인번호 등) 다른 회원의 건
            logger.warn("충전 내역 없음 - mcustNo: {}, alcoChrgAprvlNo: {}", reqVO.getMcustNo(), alcoChrgAprvlNo);
            throw new IllegalStateException("충전 내역을 찾을 수 없습니다.");
        }

        PEAPrepPointResVO.CnclInquiry resVO = new PEAPrepPointResVO.CnclInquiry();
        resVO.setAlcoChrgAprvlNo(alcoChrgAprvlNo);
        resVO.setCnclYn(cnclYn);
        return resVO;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
