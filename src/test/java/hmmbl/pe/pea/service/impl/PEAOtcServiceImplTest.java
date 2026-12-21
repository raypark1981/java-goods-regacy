package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAOtcCreHisVO;
import hmmbl.pe.pea.vo.PEAOtcReq;
import hmmbl.pe.pea.vo.PEAOtcResVO;
import org.junit.jupiter.api.Test;

import javax.servlet.http.HttpServletRequest;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PEAOtcServiceImplTest {

    /** 호출 기록용 stub DAO. activeCntByAttempt[i] = (i+1)번째 활성 코드 중복 조회가 돌려줄 건수 (끝나면 마지막 값 반복). */
    private static class Stub {
        final List<String> checkedCodes = new ArrayList<>();
        final AtomicReference<PEAOtcCreHisVO> inserted = new AtomicReference<>();
        final PEAOtcDAO dao;
        String crdNo;   // selectCustCrdNo 가 돌려줄 카드번호 (null=카드 없음)
        int duplicateFailures;                       // insertOtcCreHis 가 앞에서부터 PK 중복(DuplicateKeyException)으로 실패할 횟수
        final List<Integer> insertedSeqs = new ArrayList<>();   // insert 시도마다 쓴 OTC_CRE_SEQ
        int maxSeq = 0;                              // selectMaxOtcCreSeq 가 돌려줄 값 (0=이력 없음). insert 시도 때마다 다른 요청이 먼저 커밋한 것처럼 1씩 늘린다

        Stub(int... activeCntByAttempt) {
            CustInfoVO cust = new CustInfoVO();
            cust.setCustNm("테스트일");
            dao = (PEAOtcDAO) Proxy.newProxyInstance(PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "selectCustInfo":
                                return cust;
                            case "selectCustCrdNo":
                                return crdNo;
                            case "selectActiveOtcCnt": {
                                checkedCodes.add((String) args[0]);
                                int i = Math.min(checkedCodes.size() - 1, activeCntByAttempt.length - 1);
                                return activeCntByAttempt[i];
                            }
                            case "selectMaxOtcCreSeq": {
                                if (maxSeq == 0) {
                                    return null;   // 첫 발급
                                }
                                java.util.Map<String, Object> m = new java.util.HashMap<>();
                                m.put("OTC_CRE_SEQ", maxSeq);
                                return m;
                            }
                            case "insertOtcCreHis":
                                PEAOtcCreHisVO vo = (PEAOtcCreHisVO) args[0];
                                insertedSeqs.add(vo.getOtcCreSeq());
                                if (insertedSeqs.size() <= duplicateFailures) {
                                    maxSeq = vo.getOtcCreSeq();   // 다른 요청이 이 번호를 먼저 가져갔다
                                    throw new org.springframework.dao.DuplicateKeyException("ORA-00001: PK_AP_CUST_OTC_CRE_HIS");
                                }
                                inserted.set(vo);
                                return null;
                            default:
                                return null;
                        }
                    });
        }
    }

    private HttpServletRequest request() {
        return request(null);
    }

    /** oauserId 헤더 값을 가진 요청 (null=헤더 없음). */
    private HttpServletRequest request(String oauserId) {
        return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (p, m, a) -> {
                    if ("getRemoteAddr".equals(m.getName())) {
                        return "127.0.0.1";
                    }
                    if ("getHeader".equals(m.getName()) && "oauserId".equalsIgnoreCase((String) a[0])) {
                        return oauserId;
                    }
                    return null;
                });
    }

    private PEAOtcReq.Issue issueReq() {
        PEAOtcReq.Issue req = new PEAOtcReq.Issue();
        req.setMcustNo("TEST0001");
        return req;
    }

    @Test
    void issueOtc_활성_코드와_안_겹치면_첫_시도_코드로_발급() throws Exception {
        Stub stub = new Stub(0);

        PEAOtcResVO.Issue res = new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request());

        assertEquals(1, stub.checkedCodes.size());
        assertEquals(stub.checkedCodes.get(0), res.getOtcBcdCd());
        assertEquals(stub.checkedCodes.get(0), stub.inserted.get().getOtcBcdCd());
        assertTrue(res.getOtcBcdCd().startsWith("750003"));
        assertEquals(20, res.getOtcBcdCd().length());
    }

    @Test
    void issueOtc_활성_코드와_겹치면_다시_생성해서_안_겹치는_코드로_insert() throws Exception {
        Stub stub = new Stub(1, 1, 0);   // 1·2번째는 겹침, 3번째에 성공

        PEAOtcResVO.Issue res = new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request());

        assertEquals(3, stub.checkedCodes.size());
        assertNotEquals(stub.checkedCodes.get(0), stub.checkedCodes.get(2));       // 겹친 코드를 그대로 쓰지 않음
        assertEquals(stub.checkedCodes.get(2), res.getOtcBcdCd());                 // 응답은 마지막(통과한) 코드
        assertEquals(stub.checkedCodes.get(2), stub.inserted.get().getOtcBcdCd()); // insert 도 같은 코드
    }

    @Test
    void issueOtc_계속_겹치면_insert_없이_실패() {
        Stub stub = new Stub(1);          // 항상 겹침

        assertThrows(IllegalStateException.class, () -> new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request()));

        assertEquals(10, stub.checkedCodes.size());   // OTC_CODE_MAX_ATTEMPTS
        assertNull(stub.inserted.get());              // 이력 테이블에는 아무것도 안 들어감
    }

    // ===== 발급: ptcoId/ptcoChId 는 헤더 oauserId 에서, crdNo 는 고객번호로 조회 (요청 JSON 으로 받지 않음) =====

    @Test
    void issueOtc_oauserId_8자면_앞4자_ptcoId_뒤4자_ptcoChId로_저장() throws Exception {
        Stub stub = new Stub(0);

        new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request("H0000001"));

        assertEquals("H000", stub.inserted.get().getPtcoId());
        assertEquals("0001", stub.inserted.get().getPtcoChId());
    }

    @Test
    void issueOtc_oauserId가_8자보다_길면_ptcoChId는_4자까지만() throws Exception {
        Stub stub = new Stub(0);

        new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request("H0000001EXTRA"));

        assertEquals("H000", stub.inserted.get().getPtcoId());
        assertEquals("0001", stub.inserted.get().getPtcoChId());
    }

    @Test
    void issueOtc_oauserId가_4자면_ptcoChId는_비운다() throws Exception {
        Stub stub = new Stub(0);

        new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request("H000"));

        assertEquals("H000", stub.inserted.get().getPtcoId());
        assertNull(stub.inserted.get().getPtcoChId());
    }

    @Test
    void issueOtc_oauserId_헤더가_없거나_4자_미만이면_비우고_발급은_계속() throws Exception {
        Stub none = new Stub(0);
        PEAOtcResVO.Issue res = new PEAOtcServiceImpl(none.dao).issueOtc(issueReq(), request(null));
        assertNull(none.inserted.get().getPtcoId());
        assertNull(none.inserted.get().getPtcoChId());
        assertEquals(20, res.getOtcBcdCd().length());

        Stub blank = new Stub(0);
        new PEAOtcServiceImpl(blank.dao).issueOtc(issueReq(), request("  "));
        assertNull(blank.inserted.get().getPtcoId());

        Stub shortId = new Stub(0);
        new PEAOtcServiceImpl(shortId.dao).issueOtc(issueReq(), request("H00"));
        assertNull(shortId.inserted.get().getPtcoId());
        assertNull(shortId.inserted.get().getPtcoChId());
    }

    @Test
    void issueOtc_카드가_있으면_crdNo_저장_없으면_비움() throws Exception {
        Stub withCard = new Stub(0);
        withCard.crdNo = "1234567890123456";
        new PEAOtcServiceImpl(withCard.dao).issueOtc(issueReq(), request());
        assertEquals("1234567890123456", withCard.inserted.get().getCrdNo());

        Stub noCard = new Stub(0);
        new PEAOtcServiceImpl(noCard.dao).issueOtc(issueReq(), request());
        assertNull(noCard.inserted.get().getCrdNo());   // SQL 에서 NOT NULL 컬럼용 '-' 로 저장

        Stub tooLong = new Stub(0);
        tooLong.crdNo = "12345678901234567890";         // 16 byte 초과 → 자르지 않고 비움
        new PEAOtcServiceImpl(tooLong.dao).issueOtc(issueReq(), request());
        assertNull(tooLong.inserted.get().getCrdNo());
    }

    @Test
    void Issue는_ptcoId_ptcoChId_crdNo를_JSON으로_받지_않는다() throws Exception {
        String json = "{\"mcustNo\":\"TEST0001\",\"ptcoId\":\"HACK\",\"ptcoChId\":\"HACK\",\"crdNo\":\"1111222233334444\"}";

        PEAOtcReq.Issue issue = new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, PEAOtcReq.Issue.class);

        assertEquals("TEST0001", issue.getMcustNo());
        assertNull(issue.getPtcoId());
        assertNull(issue.getPtcoChId());
        assertNull(issue.getCrdNo());
    }

    @Test
    void issueOtc_PK_중복이면_번호를_다시_구해_재시도해서_성공한다() throws Exception {
        Stub stub = new Stub(0);
        stub.maxSeq = 4;
        stub.duplicateFailures = 2;   // 5번, 6번이 다른 요청에 먼저 쓰임 → 7번에 성공

        PEAOtcResVO.Issue res = new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request());

        assertEquals(java.util.Arrays.asList(5, 6, 7), stub.insertedSeqs);
        assertEquals(7, stub.inserted.get().getOtcCreSeq());
        assertEquals(res.getOtcBcdCd(), stub.inserted.get().getOtcBcdCd());   // OTC 값은 그대로
        assertEquals(1, stub.checkedCodes.size());                              // 코드 중복 검사는 다시 안 한다
    }

    @Test
    void issueOtc_PK_중복이_5번_계속되면_발급_실패() {
        Stub stub = new Stub(0);
        stub.duplicateFailures = 99;

        assertThrows(IllegalStateException.class, () -> new PEAOtcServiceImpl(stub.dao).issueOtc(issueReq(), request()));

        assertEquals(5, stub.insertedSeqs.size());
    }

    @Test
    void issueOtc_중복_키가_아닌_DB_오류는_재시도하지_않는다() {
        Stub stub = new Stub(0);
        PEAOtcDAO failing = (PEAOtcDAO) Proxy.newProxyInstance(PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (p, m, a) -> {
                    if ("insertOtcCreHis".equals(m.getName())) {
                        stub.insertedSeqs.add(1);
                        throw new org.springframework.dao.DataIntegrityViolationException("ORA-01400");
                    }
                    return m.invoke(stub.dao, a);
                });

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> new PEAOtcServiceImpl(failing).issueOtc(issueReq(), request()));

        assertEquals(1, stub.insertedSeqs.size());
    }
}
