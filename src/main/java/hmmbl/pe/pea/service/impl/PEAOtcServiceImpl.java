package hmmbl.pe.pea.service.impl;

import hmmbl.pe.pea.service.PEAOtcService;
import hmmbl.pe.pea.service.dao.PEAOtcDAO;
import hmmbl.pe.pea.vo.CustInfoVO;
import hmmbl.pe.pea.vo.PEAOtcCreHisVO;
import hmmbl.pe.pea.vo.PEAOtcReq;
import hmmbl.pe.pea.vo.PEAOtcResVO;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class PEAOtcServiceImpl implements PEAOtcService {

    private static final Logger logger = LoggerFactory.getLogger(PEAOtcServiceImpl.class);

    private static final DateTimeFormatter DTM_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    // OTC_BCD_CD 규칙: "750003"으로 시작하는 20자리 숫자
    private static final String OTC_CODE_PREFIX = "750003";
    private static final int OTC_CODE_TOTAL_LENGTH = 20;
    private static final String OTC_CODE_DIGITS = "0123456789";
    // 임시 확인 TODO 실제 유효시간 정책 확인 필요. 현재는 임시값 5분.
    private static final long OTC_VALID_MINUTES = 5;
    // 활성 OTC 와 값이 겹치면 다시 생성하는 최대 횟수 (20자리 중 14자리 난수라 현실적으로 1번에 끝남)
    private static final int OTC_CODE_MAX_ATTEMPTS = 10;

    // OTC 발급: 참여사ID/채널ID 는 요청 헤더 oauserId(8자: ptcoId 4 + ptcoChId 4)에서 꺼낸다
    private static final String OAUSER_ID_HEADER = "oauserId";
    private static final int PTCO_ID_LENGTH = 4;
    private static final int CRD_NO_MAX_BYTES = 16; // AP_CUST_OTC_CRE_HIS.CRD_NO

    // OTC_CRE_SEQ 는 MAX+1 로 채번해서, 같은 고객의 요청이 동시에 들어오면 PK(ORA-00001) 중복이 난다. 그때 번호를 다시 구해 insert 하는 최대 횟수
    private static final int OTC_CRE_SEQ_MAX_ATTEMPTS = 5;
    // 재시도 전 무작위 대기(ms). 같은 순간에 몰려 실패한 요청들이 같은 시점에 다시 MAX 를 읽어 또 부딪히지 않게 재시도 시점을 흩어 준다
    private static final int OTC_CRE_SEQ_RETRY_WAIT_MIN_MS = 10;
    private static final int OTC_CRE_SEQ_RETRY_WAIT_MAX_MS = 50;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final PEAOtcDAO peaOtcDAO;

    /** OTC 발급. */
    @Override
    public PEAOtcResVO.Issue issueOtc(PEAOtcReq.Issue reqVO, HttpServletRequest request) throws Exception {
        logger.debug("issueOtc start");

        validateCustExists(reqVO.getMcustNo());
        fillIssueInfo(reqVO, request);

        LocalDateTime now = LocalDateTime.now();
        String issuDtm = now.format(DTM_FORMATTER);
        String vlidEndDtm = now.plusMinutes(OTC_VALID_MINUTES).format(DTM_FORMATTER);
        String otcBcdCd = generateUniqueOtcCode(issuDtm);

        PEAOtcCreHisVO otcVO = new PEAOtcCreHisVO();
        otcVO.setMcustNo(reqVO.getMcustNo());
        otcVO.setOtcBcdCd(otcBcdCd);
        otcVO.setIssuDtm(issuDtm);
        otcVO.setVlidEndDtm(vlidEndDtm);
        otcVO.setUseYn("N");
        otcVO.setPtcoId(reqVO.getPtcoId());
        otcVO.setPtcoChId(reqVO.getPtcoChId());
        otcVO.setCrdNo(reqVO.getCrdNo());
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        otcVO.setRgstId(reqVO.getMcustNo());
        otcVO.setRgstIp(request.getRemoteAddr());
        otcVO.setChgpId(reqVO.getMcustNo());
        otcVO.setChgpIp(request.getRemoteAddr());
        insertOtcCreHisWithRetry(otcVO);

        logger.info("OTC 발급 완료 - mcustNo: {}", reqVO.getMcustNo());

        PEAOtcResVO.Issue resVO = new PEAOtcResVO.Issue();
        resVO.setMcustNo(reqVO.getMcustNo());
        resVO.setOtcBcdCd(otcBcdCd);
        resVO.setVlidEndDtm(vlidEndDtm);

        logger.debug("issueOtc end");
        return resVO;
    }

    /**
     * 발급 요청의 ptcoId/ptcoChId/crdNo 를 서버에서 채운다 (클라이언트가 보내지 않는다). 못 구하면 비워 두고 발급은 계속한다.
     * - ptcoId/ptcoChId: 요청 헤더 oauserId 의 앞 4자 / 나머지 중 최대 4자 (예: H0000001 → H000, 0001). 헤더가 없거나 4자 미만이면 둘 다 비움.
     * - crdNo: 고객번호로 카드 마스터에서 조회. 카드가 없으면 비움(저장 시 '-').
     */
    void fillIssueInfo(PEAOtcReq.Issue reqVO, HttpServletRequest request) {
        String oauserId = request == null ? null : request.getHeader(OAUSER_ID_HEADER);
        if (oauserId != null && !oauserId.trim().isEmpty()) {
            String trimmed = oauserId.trim();
            String ptcoId = trimmed.length() >= PTCO_ID_LENGTH ? trimmed.substring(0, PTCO_ID_LENGTH) : null;
            String rest = trimmed.length() > PTCO_ID_LENGTH ? trimmed.substring(PTCO_ID_LENGTH) : "";
            String ptcoChId = rest.isEmpty() ? null : rest.substring(0, Math.min(PTCO_ID_LENGTH, rest.length()));
            if (ptcoId == null || isOverBytes(ptcoId, PTCO_ID_LENGTH) || isOverBytes(ptcoChId, PTCO_ID_LENGTH)) {
                logger.warn("oauserId 형식이 맞지 않아 참여사ID/채널ID 를 비워 둠 - length: {}", trimmed.length());
            } else {
                reqVO.setPtcoId(ptcoId);
                reqVO.setPtcoChId(ptcoChId);
            }
        }

        String crdNo = peaOtcDAO.selectCustCrdNo(reqVO.getMcustNo());
        if (crdNo != null && !crdNo.trim().isEmpty()) {
            if (isOverBytes(crdNo, CRD_NO_MAX_BYTES)) {
                // ID 성격 값이라 자르면 틀린 값이 저장된다 - 자르지 않고 비운다.
                logger.warn("카드번호가 컬럼 크기({} byte)를 넘어 비워 둠 - mcustNo: {}", CRD_NO_MAX_BYTES, reqVO.getMcustNo());
            } else {
                reqVO.setCrdNo(crdNo.trim());
            }
        }
    }

    private static boolean isOverBytes(String value, int maxBytes) {
        return value != null && value.getBytes(StandardCharsets.UTF_8).length > maxBytes;
    }

    /** OTC 검증(사용 처리). */
    @Override
    public PEAOtcResVO.Verify verifyOtc(PEAOtcReq.Verify reqVO, HttpServletRequest request) throws Exception {
        logger.debug("verifyOtc start");

        if (reqVO.getOtcBcdCd() == null || reqVO.getOtcBcdCd().isEmpty()) {
            throw new IllegalStateException("OTC 값이 없습니다.");
        }

        PEAOtcCreHisVO otcVO = peaOtcDAO.selectOtcCreHisByCode(reqVO.getOtcBcdCd());
        if (otcVO == null) {
            logger.warn("존재하지 않는 OTC 검증 시도 - otcBcdCd: {}", reqVO.getOtcBcdCd());
            throw new IllegalStateException("존재하지 않는 OTC입니다.");
        }
        validateCustExists(otcVO.getMcustNo());
        if ("Y".equals(otcVO.getUseYn())) {
            logger.warn("이미 사용된 OTC 검증 시도 - mcustNo: {}, otcCreSeq: {}", otcVO.getMcustNo(), otcVO.getOtcCreSeq());
            throw new IllegalStateException("이미 사용된 OTC입니다.");
        }

        String now = LocalDateTime.now().format(DTM_FORMATTER);
        if (otcVO.getVlidEndDtm() != null && now.compareTo(otcVO.getVlidEndDtm()) > 0) {
            logger.warn("만료된 OTC 검증 시도 - mcustNo: {}, otcCreSeq: {}", otcVO.getMcustNo(), otcVO.getOtcCreSeq());
            throw new IllegalStateException("만료된 OTC입니다.");
        }

        // POS 전달값은 실제 원장 식별값이라 임의로 자르면 안 됨 - DB 컬럼 크기 초과 시 명확한 에러로 막는다.
        validateMaxBytes("승인원장번호(aprvlLedgNo)", reqVO.getAprvlLedgNo(), 18);
        validateMaxBytes("승인원장상세번호(apledgPtcno)", reqVO.getApledgPtcno(), 19);
        validateMaxBytes("참여사ID(ptcoId)", reqVO.getPtcoId(), 4);
        validateMaxBytes("참여사채널ID(ptcoChId)", reqVO.getPtcoChId(), 4);
        validateMaxBytes("카드번호(crdNo)", reqVO.getCrdNo(), 16);

        otcVO.setUseYn("Y");
        otcVO.setUseDtm(now);
        otcVO.setAprvlLedgNo(reqVO.getAprvlLedgNo());
        otcVO.setApledgPtcno(reqVO.getApledgPtcno());
        otcVO.setPtcoId(reqVO.getPtcoId());
        otcVO.setPtcoChId(reqVO.getPtcoChId());
        otcVO.setCrdNo(reqVO.getCrdNo());
        // 임시 확인 TODO 세션 로그인 정보(등록자ID)로 교체 필요. 현재는 임시값.
        otcVO.setChgpId(otcVO.getMcustNo());
        otcVO.setChgpIp(request.getRemoteAddr());

        int updatedCount = peaOtcDAO.updateOtcUsed(otcVO);
        if (updatedCount == 0) {
            // 동시에 같은 OTC로 두 번 검증을 시도한 경합 상황(둘 중 하나만 성공)으로 추정.
            logger.warn("OTC 사용 처리 실패(0건 갱신) - mcustNo: {}, otcCreSeq: {}", otcVO.getMcustNo(), otcVO.getOtcCreSeq());
            throw new IllegalStateException("OTC 처리에 실패했습니다. 다시 시도해주세요.");
        }

        logger.info("OTC 검증 완료 - mcustNo: {}, otcCreSeq: {}", otcVO.getMcustNo(), otcVO.getOtcCreSeq());

        PEAOtcResVO.Verify resVO = new PEAOtcResVO.Verify();
        resVO.setMcustNo(otcVO.getMcustNo());
        resVO.setMessage("OTC 검증 완료");

        logger.debug("verifyOtc end");
        return resVO;
    }

    /** MCUST_NO가 CU_CUST_INF에 존재하는 고객인지 확인한다. 없으면 예외를 던진다. */
    private void validateCustExists(String mcustNo) {
        if (mcustNo == null || mcustNo.isEmpty()) {
            throw new IllegalStateException("통합회원번호가 없습니다.");
        }
        CustInfoVO custInfo = peaOtcDAO.selectCustInfo(mcustNo);
        if (custInfo == null) {
            logger.warn("존재하지 않는 고객 - mcustNo: {}", mcustNo);
            throw new IllegalStateException("존재하지 않는 고객입니다.");
        }
    }

    /**
     * DB 컬럼 크기(BYTE) 초과 여부를 미리 검증한다. 값이 null이면 통과(컬럼이 nullable인 경우).
     * ORA-12899(값이 너무 큼)를 DB까지 안 가고 여기서 명확한 메시지로 막기 위함.
     */
    private void validateMaxBytes(String fieldLabel, String value, int maxBytes) {
        if (value == null) {
            return;
        }
        int actualBytes = value.getBytes(StandardCharsets.UTF_8).length;
        if (actualBytes > maxBytes) {
            throw new IllegalStateException(
                    String.format("%s 값이 너무 깁니다. (실제: %d byte, 최대: %d byte)", fieldLabel, actualBytes, maxBytes));
        }
    }

    /**
     * OTC 생성 이력 insert. OTC_CRE_SEQ 는 고객별 MAX+1 이라 같은 고객의 요청이 거의 동시에 들어오면(참여사 재시도, 중복 호출 등) 같은 번호를
     * 가져가 PK 중복(DuplicateKeyException)이 난다. 그때는 번호를 다시 구해서 최대 {@value #OTC_CRE_SEQ_MAX_ATTEMPTS}번까지 다시 insert 한다(재시도 전 10~50ms 무작위 대기).
     * 중복 키가 아닌 오류는 재시도하지 않고 그대로 던진다. OTC 값(otcVO.otcBcdCd)은 그대로 쓴다.
     */
    private void insertOtcCreHisWithRetry(PEAOtcCreHisVO otcVO) {
        for (int attempt = 1; ; attempt++) {
            Map<String, Object> maxOtcCreSeqMap = peaOtcDAO.selectMaxOtcCreSeq(otcVO.getMcustNo());
            Number maxOtcCreSeq = maxOtcCreSeqMap == null ? null : (Number) maxOtcCreSeqMap.get("OTC_CRE_SEQ");
            otcVO.setOtcCreSeq(maxOtcCreSeq == null ? 1 : maxOtcCreSeq.intValue() + 1);
            try {
                peaOtcDAO.insertOtcCreHis(otcVO);
                return;
            } catch (DuplicateKeyException e) {
                if (attempt >= OTC_CRE_SEQ_MAX_ATTEMPTS) {
                    logger.error("OTC 생성 이력 PK 중복으로 {}번 시도해도 발급하지 못함 - mcustNo: {}", attempt, otcVO.getMcustNo(), e);
                    throw new IllegalStateException("OTC 발급에 실패했습니다. 다시 시도해주세요.");
                }
                logger.warn("OTC 생성 이력 PK 중복(동시 발급), 번호를 다시 구해 재시도 - mcustNo: {}, 시도 {}/{}, otcCreSeq: {}",
                        otcVO.getMcustNo(), attempt, OTC_CRE_SEQ_MAX_ATTEMPTS, otcVO.getOtcCreSeq());
                sleepRandom(OTC_CRE_SEQ_RETRY_WAIT_MIN_MS, OTC_CRE_SEQ_RETRY_WAIT_MAX_MS);
            }
        }
    }

    /** minMs ~ maxMs 사이 무작위로 쉰다. 충돌이 난 요청의 스레드만 쉬고, 다른 요청에는 영향이 없다. */
    private void sleepRandom(int minMs, int maxMs) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(minMs, maxMs + 1));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OTC 발급이 중단되었습니다.", ie);
        }
    }

    /**
     * 활성(미사용 + 유효기간 내) OTC 와 겹치지 않는 값을 생성한다. insert 전에 DB 로 확인하고, 겹치면 다시 생성한다.
     * verifyOtc 가 OTC 값만으로 발급 건을 찾기 때문에, 활성 코드가 둘 이상이면 엉뚱한 고객의 건이 검증될 수 있어서다.
     * (확인과 insert 사이의 동시 발급 경합까지 막으려면 DB 유니크 인덱스가 따로 필요 - 문서의 "중복 방지" 참고)
     */
    private String generateUniqueOtcCode(String nowDtm) {
        for (int attempt = 1; attempt <= OTC_CODE_MAX_ATTEMPTS; attempt++) {
            String code = generateOtcCode();
            if (peaOtcDAO.selectActiveOtcCnt(code, nowDtm) == 0) {
                return code;
            }
            logger.warn("활성 OTC 와 값이 겹쳐 다시 생성 - 시도 {}/{}", attempt, OTC_CODE_MAX_ATTEMPTS);
        }
        throw new IllegalStateException("OTC 발급에 실패했습니다. 다시 시도해주세요.");
    }

    private String generateOtcCode() {
        StringBuilder sb = new StringBuilder(OTC_CODE_PREFIX);
        int randomLength = OTC_CODE_TOTAL_LENGTH - OTC_CODE_PREFIX.length();
        for (int i = 0; i < randomLength; i++) {
            sb.append(OTC_CODE_DIGITS.charAt(RANDOM.nextInt(OTC_CODE_DIGITS.length())));
        }
        return sb.toString();
    }
}
