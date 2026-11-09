# 충전 인증(앱 푸시 / QR) API 작업정리

## 왜 만들었나
`nextjs-approuter` 의 충전 화면(`/pay/rechargePay`)에서 [충전하기]를 누르면 (설계도 13번)
**앱 푸시를 보내고 동시에** "h.point 앱 알림 또는 QR 스캔으로 인증을 진행해주세요" 화면(`/pay/rechargeAuth`, 16번)을 띄운다.
그 화면은 **인증이 끝났는지 2초 간격으로 폴링**한다. 그 두 동작(인증 요청 / 상태 폴링)에 필요한 API다.

## 동작 방식
1. **인증 요청** `chargeAuthPush.nhd` — 요청 `{mcustNo, chrgAmt(Integer), acntSeq}`. 은행명/계좌번호는 받지 않고 `PEAAutoChargeDAO.selectChrgAcntList(mcustNo, acntSeq)` 로 서버가 조회한다(없는/남의/삭제된 계좌는 `등록된 충전계좌가 없습니다`로 거절).
   - DB 시각(`SELECT SYSDATE`)을 "인증 시작 시각"으로 잡는다. (WAS 와 DB 시계가 달라도 `REG_DTM` 과 같은 시계끼리 비교하려고)
   - `{고객번호, 금액, DB 시작시각, 유효시간...}` 을 **Redis(`StringRedisTemplate`)에 TTL(유효시간 + 60초)과 함께 저장**.
   - 앱 푸시 발송(`PEBChargeAuthPushSender`, **껍데기**). 푸시가 실패해도 QR 로 인증할 수 있어 요청은 성공으로 응답하고 `pushYn=N` 으로 알려준다.
2. **상태 폴링** `chargeAuthStatus.nhd`
   - 인증 시작 시각부터 유효시간(기본 **180초 = 3분**) 안에 `CU_SIMP_CERT_HIS` 에 **이 고객의** 간편인증 row(목적 `32`, 유형 `04`)가 있으면 `APPROVED`.
     (그 테이블은 성공/실패와 상관없이 row 가 들어가지만, **row 가 있으면 성공으로 본다**)
   - 없고 유효시간이 지났으면 `EXPIRED`, 아니면 `PENDING` + 남은 초.
3. **테스트용** `chargeAuthApproveTest.nhd`: 앱 인증 없이 승인 처리 (운영 배포 금지).

## 안전장치
- 조회는 항상 `MCUST_NO` 로 한정 (다른 고객의 인증이 내 인증 완료로 잡히지 않게).
- **알고 감수하는 것**: 간편인증 row 에는 어느 충전 요청의 인증인지가 없어서, 같은 고객이 동시에 건 요청(탭 2개 등)은 인증 1번으로 모두 완료될 수 있다. (중복 사용 방지는 하지 않음. 필요하면 인증 DB 설계에서 요청 식별자를 남기는 쪽으로 풀어야 한다)
- 인증 요청 만료는 Redis TTL 이 알아서 지운다. 완료 후에는 300초 더 남겨 완료 상태를 재확인할 수 있게 함.
- 폴링 SQL 은 `IX_CU_SIMP_CERT_HIS_01`(`MCUST_NO`) 인덱스를 탄다 (사용자가 회사 DB에서 확인). 부하가 문제되면 SQL 실행 간격을 폴링보다 길게(4~6초) 늘리는 방법이 있다.
- 인증 유효시간을 화면 타이머와 DB 조회 구간이 같은 값(`PEBChargeAuthServiceImpl.VALID_SEC`(180초, 서버에서만 정하고 요청으로 바꿀 수 없음))으로 쓴다.

## 만든 것 (패키지 `hmmbl.pe.peb`)
| 파일 | 역할 |
|---|---|
| `web/PEBChargeAuthController` | `/pe/peb/chargeAuth*.nhd`, `@CrossOrigin(origins = "http://localhost:3000")` (프로토타입 전용) |
| `service/PEBChargeAuthService` + `impl/PEBChargeAuthServiceImpl` | 위 동작 전체 |
| `service/impl/PEBChargeAuthServiceImpl` 안의 `redisInsertAuth` / `redisUpdateAuth` / `redisSelectAuth` | 회사 `redisInsert`/`redisSelect` 와 같은 구조로 `StringRedisTemplate`을 바로 사용 (암호화 없음) |
| `service/impl/PEBLocalRedisConfig` | **로컬 전용** `StringRedisTemplate` 빈 (회사 프로젝트에는 복사 금지 — 이미 빈이 있음). 기본 localhost:6379 |
| `service/PEBChargeAuthPushSender` + `impl/PEBChargeAuthLogPushSender` | 앱 푸시 껍데기. 로그만 남김 → **실제 푸시 호출로 채울 곳** |
| `service/dao/PEBChargeAuthDAO` + `resources/mapper/pe/peb/PEBChargeAuthMapper.xml` | `selectDbNow`, `selectSimpCertList` |
| `vo/PEBChargeAuthReq`, `PEBChargeAuthResVO` | 요청/응답 VO. 간편인증 이력 조회(`selectSimpCertList`)는 VO 없이 `List<Map>` (키는 컬럼명 대문자: `SIMP_CERT_REQN_SEQ`, `MCUST_NO`, `REG_DTM`) |
| `src/test/.../PEBChargeAuthServiceImplTest` 등 | 서비스 단위 테스트 (시계를 흘려보내는 가짜 시계 + 가짜 `StringRedisTemplate`) |

## Redis 쓰는 법
- `pom.xml` 에 `spring-data-redis 2.7.18` + `lettuce-core 6.1.10.RELEASE` 를 추가했다.
- 서비스가 `StringRedisTemplate` 을 직접 주입받아 쓴다. **회사 프로젝트처럼 이미 빈이 있으면 그대로 동작**한다.
- 이 로컬에는 Redis 설정이 없어서 `PEBLocalRedisConfig` 가 빈을 만든다 (기본 `localhost:6379`, 바꾸려면 JVM 옵션 `-Dredis.host=... -Dredis.port=...` 또는 환경변수 `REDIS_HOST`/`REDIS_PORT`).
  연결은 쓰는 순간에 맺으므로 Redis 가 없어도 서버 시작은 막히지 않고, 충전 인증 API 를 호출할 때만 오류가 난다.
- 키: 인증 요청 `{redisKey}:event:authpush` (redisKey = UUID, 화면의 authId). 값은 JSON 문자열 그대로 (키/값 암호화 없음).
- 회사 `redisInsert`/`redisSelect` 와 **다른 점**: ① `map.toString()` 대신 JSON 저장(다시 객체로 읽어야 해서) ② Redis 예외를 `printStackTrace` 로 삼키지 않고 로그 후 다시 던짐(삼키면 Redis 가 죽어도 화면은 성공으로 알고 폴링이 "없는 인증"으로 끝남) ③ `redisSelectAuth` 는 읽은 뒤 키를 지우지 않음(폴링으로 여러 번 읽음, 만료는 TTL) ④ 완료 상태 갱신용 `redisUpdateAuth` 추가 ⑤ 시각은 테스트용 `nowMillis()` 사용. 

## 회사 프로젝트에 옮길 때 채울 곳
1. **앱 푸시**: `PEBChargeAuthLogPushSender.send(...)` 안을 실제 푸시 호출로. 딥링크 형식은 `PEBChargeAuthServiceImpl.DEEP_LINK_PREFIX`.
2. **간편인증 조회 조건**: `CERT_PURPSE_GBCD`(`32`), `CERT_TYPE_GBCD`(`04`) 는 사진 속 예시 값. 충전하기 전용 코드가 있으면 교체. 컬럼/인덱스는 `docs/project/tables/CU_SIMP_CERT_HIS.md` 참고.
3. `@CrossOrigin` 제거, `chargeAuthApproveTest.nhd` 운영 제외, 회원번호는 요청값이 아니라 로그인 세션에서.
4. `PEBLocalRedisConfig` 는 복사하지 않는다 (회사에는 `StringRedisTemplate` 빈이 이미 있음).

## 로컬에서 확인한 것 / 못 한 것
- 확인: 단위 테스트(프로젝트 전체 76개 통과), (Redis 단순화 전 구조로) 컨트롤러·서비스를 JDK HTTP 서버에 얹어(가짜 DAO) Next.js 화면과 끝까지 연결한 브라우저 테스트.
- **못 한 것: 실제 Redis 서버 접속** (이 맥에 Redis 서버가 없음. 가짜 `StringRedisTemplate` 으로 호출 방식과 TTL 만 확인). **실제 Oracle 에서 `selectDbNow`/`selectSimpCertList` 실행** (이 맥에는 DB/테이블이 없음). 매퍼 XML 문법만 확인. SQL 결과가 기대와 같은지 회사 DB에서 확인 필요. (`REG_DTM` 이 VARCHAR2(14) `yyyyMMddHHmmss` 라는 점은 확인됨 → 문자열 범위 비교가 맞다)
- 서버(스프링)를 재시작해야 새 빈(Redis 템플릿/푸시/DAO)과 매퍼 XML 이 반영된다.
