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

        Stub(int... activeCntByAttempt) {
            CustInfoVO cust = new CustInfoVO();
            cust.setCustNm("테스트일");
            dao = (PEAOtcDAO) Proxy.newProxyInstance(PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "selectCustInfo":
                                return cust;
                            case "selectActiveOtcCnt": {
                                checkedCodes.add((String) args[0]);
                                int i = Math.min(checkedCodes.size() - 1, activeCntByAttempt.length - 1);
                                return activeCntByAttempt[i];
                            }
                            case "insertOtcCreHis":
                                inserted.set((PEAOtcCreHisVO) args[0]);
                                return null;
                            default:
                                return null;   // selectMaxOtcCreSeq → null(첫 발급)
                        }
                    });
        }
    }

    private HttpServletRequest request() {
        return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class}, (p, m, a) -> "getRemoteAddr".equals(m.getName()) ? "127.0.0.1" : null);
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
}
