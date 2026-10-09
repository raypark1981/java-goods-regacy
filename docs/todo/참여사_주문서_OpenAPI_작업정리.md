# 참여사(제휴사) 주문서 Open API 작업정리

## 왜 만들었나

H.Point 결제충전 연동 가이드(`01.08.01 결제충전 연동 가이드`)의 "1.계열사 주문서"는 외부 제휴사가 자기 쪽에서 개발하는 화면이다.
그 화면의 "포인트/상품권/마일리지" 영역(가용포인트, 자동충전 ON/OFF, 연동계좌, 캠페인 배너)을 그리려면
제휴사가 H.Point 쪽 값을 조회할 수 있어야 해서, 그 값을 한 번에 내려주는 API를 만들었다.

- 화면 쪽 테스트용 흉내: `nextjs-sample`의 `/order` (4가지 상태 버튼으로 모양이 바뀜)
- 가이드 정리: `nextjs-approuter`의 `docs/hpoint-charge-integration-guide.md`

## 구조 (OTC Open API와 같은 2층 패턴)

```
[제휴사 서버] → (헤더: X-CLIENT-ID / X-CLIENT-SECRET, body: ptcoId...) → [Open API 게이트웨이]
                                                                          → (내부 HTTP 호출) → [hmmbl 내부 API]
```

| 층 | 패키지 | 하는 일 |
|---|---|---|
| 게이트웨이 | `hmmbl.openapi.ordersheet` (`OrderSheetOpenApiController` / `Service` / `ServiceImpl` / `Req` / `ResVO`, db 방식용 `DAO` / `OrderSheetAutoChrgVO`) | client id/secret 검증, 참여사ID 일치 확인 후 [설정에 따라](#조회-방식-두-가지-openapiordersheetsource) 내부 API를 호출하거나(internal) DB를 직접 조회한다(db) |
| 내부 API | `hmmbl.pe.pea` (`PEAPtcoOrderSheetController` / `Service` / `ServiceImpl` / `Req` / `ResVO`) | DB 조회와 응답 조립. `/pe/pea/ptcoOrderSheetInfo.nhd` |

기존 `OtcOpenApiController` + `PEAOtcController` 구조를 그대로 따랐고, 기존 파일은 하나도 수정하지 않았다.
(추가한 설정만 `openapi.properties`)

## 조회 방식 두 가지 (`openapi.ordersheet.source`)

게이트웨이가 값을 가져오는 방법을 설정 하나로 고른다. 둘 다 같은 응답을 준다. (같은 데이터에서 두 방식의 응답 JSON이 완전히 같은 것을 확인했다)

| 값 | 동작 | 언제 쓰나 |
|---|---|---|
| `internal` (기본) | `callInternal`이 hmmbl 내부 API(`/pe/pea/ptcoOrderSheetInfo.nhd`)를 HTTP로 호출 | Open API 프로젝트가 DB에 직접 붙지 않을 때 (OTC 게이트웨이와 같은 방식) |
| `db` | `selectOrderSheetInfoFromDb`가 `OrderSheetOpenApiDAO`로 DB를 직접 조회 | Open API 프로젝트에서 DB에 바로 붙을 수 있을 때. 내부 API를 한 번 더 거치지 않는다 |

- 코드 위치는 모두 `OrderSheetOpenApiServiceImpl`이다. `callInternal`은 OTC 게이트웨이의 것과 같은 예제 그대로 뒀고,
  DB 직접 조회는 그 옆에 함수로 추가했다. SQL은 `mapper/openapi/ordersheet/OrderSheetOpenApiMapper.xml`에 있다.
- **회사에서 DB에 바로 붙을 수 있으면** `openapi.properties`에서 `openapi.ordersheet.source=db`로 바꾼다.
  그때 확인할 것: 쿼리가 쓰는 테이블 4개(`CU_CUST_INF`, `AP_CUST_PNT_INF`, `AP_CUST_AUTO_CHRG_REQ_DTL`,
  `AP_CUST_CHRG_ACNT_MNG`)의 컬럼명이 같은지, 그 프로젝트의 MyBatis가 `mapper/**/*.xml`과 `@Mapper`를 스캔하는지.
- **한 방식만 쓰게 되면 나머지는 지운다.**
  - internal만: `selectOrderSheetInfoFromDb`, `OrderSheetOpenApiDAO`, `OrderSheetAutoChrgVO`, 매퍼 XML 삭제
  - db만: `callInternal`, `selectOrderSheetInfoFromInternalApi`, `openapi.internal.host`를 지우고,
    내부 API(`PEAPtcoOrderSheet*`)도 더 이상 필요 없다
- db 방식은 내부 서비스(`PEAPtcoOrderSheetServiceImpl`)와 응답 조립 로직(계좌 끝 4자리, 캠페인 하드코딩)이 겹친다.
  어느 쪽이 이 로직을 갖느냐는 DB 접근을 어디에 두느냐에 따라 정해진다.

## 호출 방법

```bash
curl -X POST http://localhost:8080/mmall/openapi/ordersheet/info \
  -H "Content-Type: application/json" \
  -H "X-CLIENT-ID: test-ptco-client-001" \
  -H "X-CLIENT-SECRET: test-ptco-secret-001" \
  -d '{"ptcoId":"999","ptcoChId":"999","mcustNo":"TEST0001"}'
```

응답 예 (자동충전 ON):

```json
{
  "result": "SUCCESS",
  "message": "",
  "data": {
    "mcustNo": "TEST0001",
    "avlbPnt": 2000,
    "autoChrgYn": "Y",
    "linkAcnt": { "bankAcntNm": "우리은행", "acntNoLast4": "7932" },
    "campYn": "Y",
    "campList": [ { "campMsg": "h.point 5만원 이상 충전 시 5% 추가적립", "campPeriod": "6/14~6/20" } ]
  }
}
```

자동충전 OFF이면 `autoChrgYn`이 `"N"`이고 `linkAcnt`가 응답에서 빠진다.
실패는 `{"result":"FAIL","message":"..."}` (인증 실패, 참여사ID 불일치, 존재하지 않는 고객 등).

## 파라미터를 어디로 받는가

| 값 | 위치 | 이유 |
|---|---|---|
| `X-CLIENT-ID`, `X-CLIENT-SECRET` | **헤더** | H.Point가 발급하는 OAuth client id/secret. secret을 URL이나 body에 두면 접속 로그/기록에 남을 수 있어 헤더로 받는다 |
| `ptcoId`, `ptcoChId`, `mcustNo` | body(일반 파라미터) | 비밀이 아닌 식별값 |

- **참여사ID는 받는 게 맞다.** 다만 요청의 `ptcoId`가 인증된 client id에 발급된 참여사ID와 같은지도 검사한다
  (다른 참여사 이름으로 조회하는 걸 막기 위함). 기본값은 `openapi.properties`의 `openapi.ordersheet.ptcoid=999`.
- 제휴사 **서버**가 호출하는 API라서 `@CrossOrigin`은 열지 않았다. 브라우저에서 직접 호출하면 secret이 화면 코드에 노출된다.
- H.Point가 토큰(access token) 방식으로 제공하면 헤더 두 개 대신 `Authorization: Bearer ...`를 받고
  `OrderSheetOpenApiServiceImpl.validateClient`만 토큰 검증으로 바꾸면 된다.

## 값의 출처 (아는 것만 구현, 나머지는 하드코딩)

| 응답 값 | 출처 | 상태 |
|---|---|---|
| `avlbPnt` 가용포인트 | `PEAAutoChargeDAO.selectAvlbPnt` (AP_CUST_PNT_INF.AVLB_PNT). 행이 없으면 0 | 실데이터 |
| `autoChrgYn` 자동충전 ON/OFF | `PEAAutoChargeDAO.selectAutoChrgReqDtl`의 AUTO_CHRG_YN. 이력이 없으면 N | 실데이터 |
| `linkAcnt` 연동계좌 | 위 조회의 1순위 계좌(은행명 + 계좌번호 **끝 4자리만**) | 실데이터 |
| `campYn`, `campList` 캠페인 배너 | `PEAPtcoOrderSheetServiceImpl`의 상수 (`DUMMY_CAMP_MSG`, `DUMMY_CAMP_PERIOD`) | **하드코딩** |

- 계좌번호 전체는 외부로 내려주지 않는다. (기존 `autoChargeInquiry.nhd`는 전체 번호가 내려가므로 그대로 재사용하지 않았다)
- 존재하지 않는 회원번호면 `존재하지 않는 고객입니다.`로 실패한다 (`selectCustInfo`).

## 확인이 필요한 부분 / 다음에 할 일

- [ ] **가용포인트 의미**: 화면의 "가용 2,000포인트"는 현재 잔액인데, `PEAAutoChargeServiceImpl.requestAutoCharge`의 주석은
      같은 컬럼 `AVLB_PNT`를 "한도 - 현재잔액이 반영된 최대충전가능금액"으로 쓰고 있다. 같은 컬럼이 두 의미로 쓰이는지
      회사 확인이 필요하다. (지금은 컬럼명 그대로 `avlbPnt`로 내려줌)
- [ ] **참여사ID 이름**: 가이드는 `ptcdId`, 이 프로젝트(OTC verify)는 `ptcoId`를 쓴다. 같은 값이면 한쪽으로 통일 확인
- [ ] **client id/secret 다건 관리**: 지금은 데모용 고정값 하나. 참여사별 관리(DB/설정)와 secret 보관 방식 결정 필요
- [ ] **캠페인 실데이터**: 캠페인 조회 쿼리/CMS가 정해지면 하드코딩 교체. 진행 중인 캠페인이 없으면 `campYn='N'` + 빈 목록
- [ ] **회원 식별**: 제휴사가 `mcustNo`를 어떻게 아는지(SSO 연동 후 매핑 등) 확인 필요. 지금은 body로 받는다
- [ ] `callInternal`(내부 HTTP 호출)이 `OtcOpenApiServiceImpl`과 중복이다. 게이트웨이가 늘어나면 공통 클라이언트로 분리

## 확인 방법

- 로컬 서버는 IntelliJ(SmartTomcat)로 띄우고, **새 코드가 반영되도록 재시작**해야 한다. DB는 `docker-compose up -d`
- `openapi.internal.host`(기본 `http://localhost:8080/mmall`)가 실제 서버 주소와 같아야 게이트웨이가 내부 API를 호출할 수 있다
- 2026-10 작성 시점 검증: JDK 11 컴파일 통과. 가짜 DAO + 가짜 내부 서버로 internal/db 두 방식 모두
  인증 거부 5종, 자동충전 ON/OFF, 계좌번호 끝 4자리 처리, 응답 변환, 두 방식의 응답 동일 여부, 잘못된 `source` 값 거부를 확인했다.
  db 방식 매퍼 XML은 MyBatis로 파싱해서 DAO와의 연결과 생성되는 SQL까지 확인했다.
  **실제 Oracle DB에서 SQL을 실행해 보거나 서버에 올려서 돌려보지는 않았다.**
