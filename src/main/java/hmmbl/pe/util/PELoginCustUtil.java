package hmmbl.pe.util;

/**
 * 로그인한 회원의 회원번호(mcustNo)를 돌려주는 곳.
 *
 * <p>프론트(Next.js 화면)는 로그인 상태로 API 를 호출하므로 회원번호를 요청에 실어 보내지 않는다.
 * 서버가 로그인 정보(세션)에서 알고 있는 값을 쓰고, 요청 본문의 mcustNo 가 있어도 무시한다
 * (클라이언트가 보낸 값을 믿으면 남의 회원번호로 조회/충전할 수 있다).
 *
 * <p>TODO 회사: 세션(로그인 정보)의 통합고객번호를 읽도록 {@link #getMcustNo()} 본문만 교체한다.
 * 호출하는 컨트롤러들은 그대로 둔다.
 *
 * <p>지금(테스트 서버)은 세션이 없어서 테스트용 고정값을 돌려준다.
 */
public final class PELoginCustUtil {

    /** 테스트 서버용 고정 회원번호. 회사에서는 세션 값으로 바뀌므로 이 상수는 옮기지 않는다. */
    private static final String TEST_MCUST_NO = "TEST0001";

    private PELoginCustUtil() {
    }

    public static String getMcustNo() {
        return TEST_MCUST_NO;
    }
}
