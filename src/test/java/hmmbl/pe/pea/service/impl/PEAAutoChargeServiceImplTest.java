package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.vo.PEARsvChrgReqDtlVO;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

public class PEAAutoChargeServiceImplTest {

    // 토스 개발자센터 > API 키에서 확인한 테스트 시크릿 키
    private static final String TEST_SECRET_KEY = "test_sk_eqRGgYO1r5jywQJZqn518QnN2Eya";
//    private static final String TEST_SECRET_KEY = "test_sk_ex6BJGQOVDJgX2B0gmA58W4w2zNb";



    // 계좌 빌링키 발급 엔드포인트
    private static final String BILLING_ISSUE_URL =
            "https://api.tosspayments.com/v1/billing/authorizations/issue";

    // postJson()은 HttpServletRequest/DAO에 의존하지 않으므로 DAO는 null로 넘겨도 된다.
    private final PEAAutoChargeServiceImpl service = new PEAAutoChargeServiceImpl(null);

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
    // RSV_CHRG_DLU_GBCD: 01=일, 02=월, 03=화, 04=수, 05=목, 06=금, 07=토, 08=말일, 09=직접입력
    // (일요일부터 시작하는 순서 - 2026-09 실데이터로 정정됨. ISO DayOfWeek 1=월~7=일과 순서가 다르므로 변환 필요)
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
    void calculateNextChrgDate_매월_말일_이번달_말일이_남아있음() {
        // 2024년은 윤년이라 2월이 29일까지. 오늘(02-10)이 말일 이전이므로 이번달 말일(02-29) 반환
        LocalDate today = LocalDate.of(2024, 2, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "08", null), today);

        assertEquals(LocalDate.of(2024, 2, 29), result);
    }

    @Test
    void calculateNextChrgDate_매월_말일_오늘이_이미_말일_다음달로_넘어감() {
        // 오늘이 이미 이번달 말일이면 "다음"이므로 다음달 말일(2024-03-31) 반환
        LocalDate today = LocalDate.of(2024, 2, 29);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "08", null), today);

        assertEquals(LocalDate.of(2024, 3, 31), result);
    }

    @Test
    void calculateNextChrgDate_매월_직접입력_이번달_지정일_남아있음() {
        // 15일 직접입력, 오늘(03-10)이 15일 이전이므로 이번달 15일 반환
        LocalDate today = LocalDate.of(2024, 3, 10);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "15"), today);

        assertEquals(LocalDate.of(2024, 3, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_직접입력_이번달_지정일_지남_다음달로_넘어감() {
        // 15일 직접입력, 오늘(03-20)이 이미 15일 지났으므로 다음달(04-15) 반환
        LocalDate today = LocalDate.of(2024, 3, 20);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "15"), today);

        assertEquals(LocalDate.of(2024, 4, 15), result);
    }

    @Test
    void calculateNextChrgDate_매월_직접입력_28일_2월평년_정상() {
        // 등록 시 1~28만 허용하므로 28일은 2월(평년 28일)에도 항상 유효 - clamp 없이 그대로 나와야 함
        LocalDate today = LocalDate.of(2023, 2, 1); // 2023년은 평년(2월 28일까지)
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "28"), today);

        assertEquals(LocalDate.of(2023, 2, 28), result);
    }

    @Test
    void calculateNextChrgDate_레거시데이터_직접입력_29이상은_방어적으로_말일로_당겨짐() {
        // validateRsvChrgDlu() 도입 전 등록됐을 수 있는 29~30 값에 대한 방어(clampToMonth) 동작 확인.
        // 2024년 2월(윤년, 29일까지)에 30을 넣으면 29일로 당겨짐.
        LocalDate today = LocalDate.of(2024, 2, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "30"), today);

        assertEquals(LocalDate.of(2024, 2, 29), result);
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
    void calculateNextChrgDate_직접입력인데_rsvChrgDlu가_숫자아니면_예외없이_null_반환() {
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "09", "말일아님"), today);

        assertNull(result);
    }

    @Test
    void calculateNextChrgDate_지원하지않는_조합이면_null_반환() {
        // 매월(02) + 요일코드(01~07) 조합은 현재 로직에서 지원 안 함 (TODO 케이스)
        LocalDate today = LocalDate.of(2024, 1, 1);
        LocalDate result = service.calculateNextChrgDate(rsvChrg("02", "01", null), today);

        assertNull(result);
    }
}
