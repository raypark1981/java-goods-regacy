package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAAutoChargeReq;
import hmmbl.pe.pea.vo.PEAAutoChargeResVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.service.dao.PEAAutoChargeDAO;
import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class PEAAutoChargeServiceImplTest {

//    var clientKey = "test_ck_0RnYX2w532EAEjKnKGDK8NeyqApQ";
    // TOSS_SECRET_KEY=test_sk_Poxy1XQL8RJMRoaKLY5K87nO5WmI

    // var clientKey = "test_ck_oEjb0gm23PwN09yJm7Rg8pGwBJn5"; // 이전에 정상 동작 확인했던 clientKey
    // TOSS_SECRET_KEY=test_sk_eqRGgYO1r5jywQJZqn518QnN2Eya  // 이전에 정상 동작 확인했던 secretKey (테스트키, 서버 호출용 - 여기서 안 씀)

    // 토스 개발자센터 > API 키에서 확인한 테스트 시크릿 키
    private static final String TEST_SECRET_KEY = "test_sk_Poxy1XQL8RJMRoaKLY5K87nO5WmI";
//    private static final String TEST_SECRET_KEY = "test_sk_ex6BJGQOVDJgX2B0gmA58W4w2zNb";



    // 계좌 빌링키 발급 엔드포인트
    private static final String BILLING_ISSUE_URL =
            "https://api.tosspayments.com/v1/billing/authorizations/issue";

    // postJson()은 HttpServletRequest/DAO에 의존하지 않으므로 DAO 2개(peaAutoChargeDAO, peaOtcDAO) 모두 null로 넘겨도 된다.
    private final PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null, null);

    @Test
    void postJson_호출_확인() throws Exception {
        JSONObject body = new JSONObject();
        body.put("authKey", "test_authKey");
        body.put("customerKey", "test_customer_001");

        JSONObject response = service.postJson(BILLING_ISSUE_URL, TEST_SECRET_KEY, body);

        System.out.println("statusCode : " + response.get("statusCode"));
        System.out.println("response   : " + response.toJSONString());

        assertNotNull(response);
        assertNotNull(response.get("statusCode"));
    }

    // ===== calculateNextChrgDate =====
    // RSV_CHRG_PRID_GBCD: 01=매주, 02=매월 (2026-09 실데이터 확인, 기존 문서엔 반대로 잘못 적혀있었음)
    // RSV_CHRG_DLU_GBCD(매주 전용): 01=일, 02=월, 03=화, 04=수, 05=목, 06=금, 07=토
    // (일요일부터 시작하는 순서 - 2026-09 실데이터로 정정됨. ISO DayOfWeek 1=월~7=일과 순서가 다르므로 변환 필요)
    // 매월은 RSV_CHRG_DLU(1~31)만 사용, 일구분은 안 씀 (08 말일/09 직접입력 폐지, 2026-10-07).
    // 그 달에 없는 일자는 그 달 말일로 계산하고, 매월은 여러 건 등록 가능 (2026-10-08).
    // (docs/project/tables/CM_CD_MST.md, docs/project/공통코드.md 참조)

    private PEARsvChrgReqDtlVO rsvChrg(String pridGbcd, String dluGbcd, String dlu) {
        PEARsvChrgReqDtlVO vo = new PEARsvChrgReqDtlVO();
        vo.setRsvChrgPridGbcd(pridGbcd);
        vo.setRsvChrgDluGbcd(dluGbcd);
        vo.setRsvChrgDlu(dlu);
        return vo;
    }

    @Test
    void calculateNextChrgDate_매주_오늘이_대상요일아님() {
        // 2024-01-02는 화요일. 매주 월요일(02) 지정 → 다음 월요일은 2024-01-08
        LocalDate today = LocalDate.of(2024, 1, 2);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "02", null), today);

        assertEquals(LocalDate.of(2024, 1, 8), result);
    }

    @Test
    void calculateNextChrgDate_매주_오늘이_대상요일임_다음주로_넘어감() {
        // 2024-01-01은 월요일. 오늘도 대상 요일이지만 "다음"이므로 오늘은 제외하고 다음주 월요일(01-08) 반환
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "02", null), today);

        assertEquals(LocalDate.of(2024, 1, 8), result);
    }

    @Test
    void calculateNextChrgDate_매주_일요일코드01() {
        // dluGbcd=01은 "일요일"이다(01=일이 시작). 2024-01-02(화)의 다음 일요일은 2024-01-07
        LocalDate today = LocalDate.of(2024, 1, 2);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "01", null), today);

        assertEquals(LocalDate.of(2024, 1, 7), result);
    }

    @Test
    void calculateNextChrgDate_매월_이번달_지정일_남아있음() {
        // 15일 지정, 오늘(03-10)이 15일 이전이므로 이번달 15일 반환
        LocalDate today = LocalDate.of(2024, 3, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 3, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_이번달_지정일_지남_다음달로_넘어감() {
        // 15일 지정, 오늘(03-20)이 이미 15일 지났으므로 다음달(04-15) 반환
        LocalDate today = LocalDate.of(2024, 3, 20);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 4, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_오늘이_지정일이면_다음달로_넘어감() {
        // "다음" 일정이므로 오늘은 제외 - 03-15 에 15일 지정이면 04-15
        LocalDate today = LocalDate.of(2024, 3, 15);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "15"), today);

        assertEquals(LocalDate.of(2024, 4, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_31일_30일까지인_달은_말일로() {
        // 4월은 30일까지 - 31일 지정은 4월 30일
        LocalDate today = LocalDate.of(2024, 4, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "31"), today);

        assertEquals(LocalDate.of(2024, 4, 30), result);
    }

    @Test
    void calculateNextChrgDate_매월_2월_평년은_28일_윤년은_29일로() {
        assertEquals(LocalDate.of(2023, 2, 28),
                service.calculateNextChrgDate(rsvChrg("02", null, "31"), LocalDate.of(2023, 2, 1)));
        assertEquals(LocalDate.of(2024, 2, 29),
                service.calculateNextChrgDate(rsvChrg("02", null, "30"), LocalDate.of(2024, 2, 1)));
    }

    @Test
    void calculateNextChrgDate_매월_28일과_30일_두건은_2월에_같은날로_수렴() {
        // 매월은 여러 건 등록 가능 - 2월(평년)엔 28일/30일 건이 둘 다 28일로 계산됨(= 그날 2번 실행되는 게 정상)
        LocalDate today = LocalDate.of(2023, 2, 1);

        assertEquals(LocalDate.of(2023, 2, 28), service.calculateNextChrgDate(rsvChrg("02", null, "28"), today));
        assertEquals(LocalDate.of(2023, 2, 28), service.calculateNextChrgDate(rsvChrg("02", null, "30"), today));
    }

    @Test
    void calculateNextChrgDate_매월_오늘이_말일로_당겨진_날이면_다음달_원래일자로() {
        // 30일 지정, 오늘이 2월 말일(02-28)이면 이번달 일정은 끝났으므로 다음달은 03-30 (말일이 아니라 원래 일자)
        LocalDate today = LocalDate.of(2023, 2, 28);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "30"), today);

        assertEquals(LocalDate.of(2023, 3, 30), result);
    }

    @Test
    void calculateNextChrgDate_매월_연말에서_다음해로_넘어감() {
        LocalDate today = LocalDate.of(2024, 12, 20);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", null, "5"), today);

        assertEquals(LocalDate.of(2025, 1, 5), result);
    }

    @Test
    void calculateNextChrgDate_매월은_일구분코드를_무시하고_충전일만_본다() {
        // 폐지된 코드(09)가 남아있는 기존 데이터여도 충전일(15)로 계산 - 배치(selectRsvChrgTargetBySchedule)와 동일 기준
        LocalDate today = LocalDate.of(2024, 3, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "15"), today);

        assertEquals(LocalDate.of(2024, 3, 15), result);
    }

    @Test
    void calculateNextChrgDate_구분코드_null이면_null_반환() {
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg(null, "01", null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("01", null, null), today));
    }

    @Test
    void calculateNextChrgDate_매주인데_dluGbcd가_말일이면_예외없이_null_반환() {
        // 잘못된 데이터(매주+말일 조합)로 인해 DayOfWeek.of(8) 같은 예외가 터지면 안 되고, null로 방어돼야 함
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "08", null), today);

        assertNull(result);
    }

    @Test
    void calculateNextChrgDate_매주인데_dluGbcd가_직접입력이면_예외없이_null_반환() {
        // DayOfWeek.of(9)도 마찬가지로 예외 없이 null 반환돼야 함
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("01", "09", "15"), today);

        assertNull(result);
    }

    @Test
    void calculateNextChrgDate_매월인데_충전일이_숫자아니면_예외없이_null_반환() {
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "말일아님"), today));
    }

    @Test
    void calculateNextChrgDate_매월인데_충전일이_없거나_범위밖이면_null_반환() {
        // 배치(selectRsvChrgTargetBySchedule)도 이런 행은 대상에서 빼고 [예약충전-무효조합] 로그로 남김
        LocalDate today = LocalDate.of(2024, 1, 1);

        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", "01", null), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "0"), today));
        assertNull(service.calculateNextChrgDate(rsvChrg("02", null, "32"), today));
    }

    // ===== validateRsvChrgReq (2026-10-07) =====
    // 금액부족(01): 기준금액 필수, 주기/요일/충전일 입력 불가
    // 지정일(02): 매주 → 요일 01~07 필수 + 충전일 불가 / 매월 → 충전일 1~31 필수 + 요일 불가

    private PEAAutoChargeReq.RsvChrgSet rsvReq(String mthd, String prid, String dluGbcd, String dlu) {
        PEAAutoChargeReq.RsvChrgSet req = new PEAAutoChargeReq.RsvChrgSet();
        req.setRsvChrgMthdGbcd(mthd);
        req.setRsvChrgPridGbcd(prid);
        req.setRsvChrgDluGbcd(dluGbcd);
        req.setRsvChrgDlu(dlu);
        req.setRsvBsicAmtGbcd("01");
        req.setRsvBsicAmt(10000);
        req.setRsvChrgAmt(30000);
        return req;
    }

    @Test
    void validateRsvChrgReq_정상값은_통과() {
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "01", "03", null)));   // 매주 화요일
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "02", null, "31")));   // 매월 31일
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("02", "02", "", "1")));      // 빈 문자열은 미입력 취급
        assertDoesNotThrow(() -> service.validateRsvChrgReq(rsvReq("01", null, null, null)));   // 금액부족
    }

    @Test
    void validateRsvChrgReq_충전방법_금액_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq(null, "01", "03", null)));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("03", "01", "03", null)));

        PEAAutoChargeReq.RsvChrgSet zeroAmt = rsvReq("02", "01", "03", null);
        zeroAmt.setRsvChrgAmt(0);
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(zeroAmt));
    }

    @Test
    void validateRsvChrgReq_금액부족_오류() {
        PEAAutoChargeReq.RsvChrgSet noBsicAmt = rsvReq("01", null, null, null);
        noBsicAmt.setRsvBsicAmt(null);
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(noBsicAmt));

        // 중복 비교가 기준금액구분(RSV_BSIC_AMT_GBCD)으로 이뤄지므로 금액부족엔 구분코드 필수
        PEAAutoChargeReq.RsvChrgSet noGbcd = rsvReq("01", null, null, null);
        noGbcd.setRsvBsicAmtGbcd("");
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(noGbcd));

        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("01", "01", "03", null)));
    }

    @Test
    void validateRsvChrgReq_지정일_주기_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", null, "03", null)));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "03", "03", null)));
    }

    @Test
    void validateRsvChrgReq_매주_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "03", "15"))); // 충전일 같이 옴
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", null, null))); // 요일 없음
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "08", null))); // 폐지된 말일
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "01", "09", null))); // 폐지된 직접입력
    }

    @Test
    void validateRsvChrgReq_매월_오류() {
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", "08", "15"))); // 요일구분 같이 옴
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, null))); // 충전일 없음
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "ab")));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "0")));
        assertThrows(IllegalStateException.class, () -> service.validateRsvChrgReq(rsvReq("02", "02", null, "32")));
    }

    // ===== selectAutoChrgTargetInfo (POS: 난수 결제KEY → mcustNo/충전금액 조회, 이름/이메일은 DB 조회해서 Charge 를 채움) =====

    private PEAAutoChargeReq.Charge stubCharge() {
        PEAAutoChargeReq.Charge c = new PEAAutoChargeReq.Charge();
        c.setMcustNo("TEST0001");   // 난수 결제KEY 로 조회된 값
        c.setChargeAmt(2000);
        return c;
    }

    private CustInfoVO stubCust() {
        CustInfoVO v = new CustInfoVO();
        v.setCustNm("테스트일");
        v.setEmailAddr("test0001@example.com");
        return v;
    }

    private PEAAutoChargeReq.ChargeRanNum ranNumReq(String mcustNo, String stlmKey) {
        PEAAutoChargeReq.ChargeRanNum req = new PEAAutoChargeReq.ChargeRanNum();
        req.setMcustNo(mcustNo);
        req.setStlmKey(stlmKey);
        return req;
    }

    /** 요청 이력 조회(PEAAutoChargeDAO)와 고객정보 조회(PEAOtcDAO)만 stub 으로 대체한 서비스. */
    private PEAAutoChargeServiceImpl posService(PEAAutoChargeReq.Charge dbRow, CustInfoVO cust) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> "selectAutoChrgTargetInfo".equals(method.getName()) ? dbRow : null);
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (proxy, method, args) -> "selectCustInfo".equals(method.getName()) ? cust : null);
        return new PEAAutoChargeServiceImpl(dao, otcDao);
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY로_조회한_mcustNo와_금액에_DB의_이름_이메일을_채움() throws Exception {
        PEAAutoChargeReq.Charge charge = posService(stubCharge(), stubCust())
                .selectAutoChrgTargetInfo(ranNumReq(null, "POSKEY00000000000001")); // 요청에 mcustNo 없어도 됨

        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(2000, charge.getChargeAmt());
        assertEquals("테스트일", charge.getCustomerName());
        assertEquals("test0001@example.com", charge.getCustomerEmail());
        assertNull(charge.getAcntSeq());                               // 계좌는 지정 안 함 → requestAutoCharge 가 1순위 사용
        assertEquals("POS_POSKEY00000000000001", charge.getOrderId()); // 결제KEY 로 orderId 고정(재호출 이중결제 방지)
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY에_해당하는_요청정보가_없으면_예외() {
        assertThrows(IllegalStateException.class,
                () -> posService(null, stubCust()).selectAutoChrgTargetInfo(ranNumReq("TEST0001", "NOPE")));
    }

    @Test
    void selectAutoChrgTargetInfo_고객정보가_없으면_중단() {
        assertThrows(IllegalStateException.class,
                () -> posService(stubCharge(), null).selectAutoChrgTargetInfo(ranNumReq(null, "POSKEY00000000000001")));
    }

    @Test
    void selectAutoChrgTargetInfo_결제KEY_없으면_예외() {
        PEAAutoChargeServiceImpl svc = posService(stubCharge(), stubCust());

        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(null));
        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(ranNumReq("TEST0001", null)));
        assertThrows(IllegalArgumentException.class, () -> svc.selectAutoChrgTargetInfo(ranNumReq("TEST0001", " ")));
    }

    // ===== requestAutoChargeWithRandomNum (서비스 일원화: 조회 → Charge 채우기 → requestAutoCharge 를 서비스가 이어서 처리) =====

    /** requestAutoCharge 호출만 가로채는 서비스 (실제 토스/NICE 호출 없이 "무엇을 넘겼는지"만 확인). */
    private PEAAutoChargeServiceImpl intercepting(PEAAutoChargeReq.Charge dbRow, CustInfoVO cust,
                                                  AtomicReference<PEAAutoChargeReq.Charge> called, PEAAutoChargeResVO result) {
        PEAAutoChargeDAO dao = (PEAAutoChargeDAO) Proxy.newProxyInstance(
                PEAAutoChargeDAO.class.getClassLoader(), new Class<?>[]{PEAAutoChargeDAO.class},
                (proxy, method, args) -> "selectAutoChrgTargetInfo".equals(method.getName()) ? dbRow : null);
        PEAOtcDAO otcDao = (PEAOtcDAO) Proxy.newProxyInstance(
                PEAOtcDAO.class.getClassLoader(), new Class<?>[]{PEAOtcDAO.class},
                (proxy, method, args) -> "selectCustInfo".equals(method.getName()) ? cust : null);
        return new PEAAutoChargeServiceImpl(dao, otcDao) {
            @Override
            public PEAAutoChargeResVO requestAutoCharge(PEAAutoChargeReq.Charge reqVO) {
                called.set(reqVO);
                return result;
            }
        };
    }

    @Test
    void requestAutoChargeWithRandomNum_조회한_Charge로_requestAutoCharge를_호출하고_결과를_그대로_돌려줌() throws Exception {
        AtomicReference<PEAAutoChargeReq.Charge> called = new AtomicReference<>();
        PEAAutoChargeResVO expected = new PEAAutoChargeResVO();

        PEAAutoChargeResVO actual = intercepting(stubCharge(), stubCust(), called, expected)
                .requestAutoChargeWithRandomNum(ranNumReq(null, "POSKEY00000000000001"));

        assertSame(expected, actual);
        PEAAutoChargeReq.Charge charge = called.get();
        assertNotNull(charge);
        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(2000, charge.getChargeAmt());
        assertEquals("테스트일", charge.getCustomerName());
        assertEquals("test0001@example.com", charge.getCustomerEmail());
        assertEquals("POS_POSKEY00000000000001", charge.getOrderId());
    }

    @Test
    void requestAutoChargeWithRandomNum_조회_실패면_결제를_호출하지_않고_예외() {
        AtomicReference<PEAAutoChargeReq.Charge> called = new AtomicReference<>();

        assertThrows(IllegalStateException.class, () -> intercepting(null, stubCust(), called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, "NOPE")));
        assertThrows(IllegalStateException.class, () -> intercepting(stubCharge(), null, called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, "POSKEY00000000000001")));
        assertThrows(IllegalArgumentException.class, () -> intercepting(stubCharge(), stubCust(), called, new PEAAutoChargeResVO())
                .requestAutoChargeWithRandomNum(ranNumReq(null, " ")));
        assertNull(called.get()); // 세 경우 모두 결제 호출 없음
    }

    // ===== Charge JSON: 이메일/이름/orderId 는 클라이언트가 보내도 받지 않음 (@JsonIgnore) =====

    @Test
    void Charge는_이메일_이름_orderId를_JSON으로_받지_않는다() throws Exception {
        String json = "{\"mcustNo\":\"TEST0001\",\"chargeAmt\":30000,"
                + "\"customerEmail\":\"hack@example.com\",\"customerName\":\"해커\",\"orderId\":\"HACK_ORDER_1\"}";

        PEAAutoChargeReq.Charge charge = new ObjectMapper().readValue(json, PEAAutoChargeReq.Charge.class);

        assertEquals("TEST0001", charge.getMcustNo());
        assertEquals(30000, charge.getChargeAmt());
        assertNull(charge.getCustomerEmail());
        assertNull(charge.getCustomerName());
        assertNull(charge.getOrderId());
    }
}
