package hmmbl.pe.peb.service.impl;

import hmmbl.pe.peb.service.PEBChargeService;
import hmmbl.pe.peb.vo.PEBChargeResVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

@Service
public class PEBChargeServiceImpl implements PEBChargeService {

    private static final Logger logger = LoggerFactory.getLogger(PEBChargeServiceImpl.class);

    // 임시 확인 TODO DB/Mapper/PG 연동 전까지 쓰는 더미 값 (회사 실캡처 값 형태를 그대로 흉내냄).
    // 실제로는:
    //  - avalPnt/waitPnt/chrgAvalPnt : 회원 보유포인트 조회 쿼리
    //  - clientKey                  : PG(Toss) 설정값 (환경변수/설정 테이블)
    //  - stlmBnftList                : 코드성 테이블 또는 정책 설정값
    //  - tcndList/banner1/2          : CMS/공통코드 조회
    private static final long DUMMY_AVAL_PNT = 50_000L;
    private static final long DUMMY_WAIT_PNT = 0L;
    private static final long DUMMY_CHRG_AVAL_PNT = 450_000L;

    @Override
    public PEBChargeResVO.ChargeWebInfoRes getChargeWebInfo(String deviceType) {
        logger.debug("getChargeWebInfo start - deviceType: {}", deviceType);

        PEBChargeResVO.HdgmInfo hdgm = new PEBChargeResVO.HdgmInfo();
        hdgm.setBanner1(null);
        hdgm.setBanner2(null);
        hdgm.setDeviceType(deviceType != null ? deviceType : "pc");
        hdgm.setClientKey(buildDummyClientKey());
        hdgm.setPosPgInf(buildDummyPosPgInf());
        hdgm.setStlmBnftList(buildDummyStlmBnftList());
        hdgm.setAvalPnt(DUMMY_AVAL_PNT);
        hdgm.setWaitPnt(DUMMY_WAIT_PNT);
        hdgm.setChrgAvalPnt(DUMMY_CHRG_AVAL_PNT);
        hdgm.setSimpStlmIdYn("N");
        hdgm.setCertYn("N");
        hdgm.setCode("0000");
        hdgm.setMessage("");
        hdgm.setPrepCrdNo("8663100100105540");

        PEBChargeResVO.ChargeWebInfo data = new PEBChargeResVO.ChargeWebInfo();
        data.setTcndList(buildDummyTcndList());
        data.setHdgm(hdgm);

        PEBChargeResVO.ChargeWebInfoRes resVO = new PEBChargeResVO.ChargeWebInfoRes();
        resVO.setCode("0000");
        resVO.setData(data);

        logger.debug("getChargeWebInfo end");
        return resVO;
    }

    private List<PEBChargeResVO.TcndInfo> buildDummyTcndList() {
        return Arrays.asList(
                buildTcnd("31", "0001", "NICE페이먼츠 이용약관", "Y", "N"),
                buildTcnd("32", "0001", "NICE페이먼츠 개인정보수집", "Y", "N")
        );
    }

    private PEBChargeResVO.TcndInfo buildTcnd(
            String tcndTypeCd, String tcndVerNo, String tcndTypeNm,
            String mndrAgrTcndYn, String mktgUtlzMndrAgrYn) {
        PEBChargeResVO.TcndInfo tcnd = new PEBChargeResVO.TcndInfo();
        tcnd.setTcndTypeCd(tcndTypeCd);
        tcnd.setTcndVerNo(tcndVerNo);
        tcnd.setTcndTypeNm(tcndTypeNm);
        tcnd.setMndrAgrTcndYn(mndrAgrTcndYn);
        tcnd.setMktgUtlzMndrAgrYn(mktgUtlzMndrAgrYn);
        return tcnd;
    }

    private PEBChargeResVO.ClientKeyInfo buildDummyClientKey() {
        PEBChargeResVO.ClientKeyInfo clientKey = new PEBChargeResVO.ClientKeyInfo();
        // 토스 테스트용 clientKey (공개키라 노출돼도 무방 - secretKey와 달리 안전함)
        clientKey.setCard("test_ck_24xLea5zVARMBGnMNlp7rQAMYNwW");
        clientKey.setSimp("test_ck_XZYkKL4Mrj1YmzON9OzkV0zJwIEW");
        return clientKey;
    }

    private PEBChargeResVO.PosPgInfo buildDummyPosPgInf() {
        PEBChargeResVO.PosPgInfo posPgInf = new PEBChargeResVO.PosPgInfo();
        posPgInf.setSrvCd("01");
        posPgInf.setSrvCdNm("TOSS");
        posPgInf.setCode("0000");
        posPgInf.setMessage("");
        return posPgInf;
    }

    private List<PEBChargeResVO.StlmBnftInfo> buildDummyStlmBnftList() {
        return Arrays.asList(
                buildStlmBnft("96", "퀵계좌이체", "TRANSFER",
                        "결제 시 0.1% 즉시 할인", "결제 시 2% 추가 적립"),
                buildStlmBnft("01", "신용카드", "CARD",
                        null, "카드사 정책에 따라 무이자 할부를 이용할 수 있습니다."),
                buildStlmBnft("10", "카카오페이", "KAKAOPAY",
                        null, "카카오페이 포인트가 함께 적립됩니다."),
                buildStlmBnft("11", "네이버페이", "NAVERPAY",
                        null, "네이버페이 포인트가 함께 적립됩니다.")
        );
    }

    private PEBChargeResVO.StlmBnftInfo buildStlmBnft(
            String stlmGbcd, String stlmGbcdNm, String payGbcd,
            String imdtDcCntn, String addAcmCntn) {
        PEBChargeResVO.StlmBnftInfo stlmBnft = new PEBChargeResVO.StlmBnftInfo();
        stlmBnft.setStlmGbcd(stlmGbcd);
        stlmBnft.setStlmGbcdNm(stlmGbcdNm);
        stlmBnft.setPayGbcd(payGbcd);
        stlmBnft.setImdtDcCntn(imdtDcCntn);
        stlmBnft.setAddAcmCntn(addAcmCntn);
        return stlmBnft;
    }
}
