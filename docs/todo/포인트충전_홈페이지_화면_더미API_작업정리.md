# 포인트충전 홈페이지 화면 더미 API 작업정리

## 왜 만들었나
`nextjs-approuter` 저장소(별도 프로젝트)에 H.Point "포인트 충전하기" 화면을 참고한 Next.js
프로토타입(`src/app/charge/page.tsx`)을 만드는 중, 그 화면이 나중에 호출할 API가 실제로는
어떤 응답 모양이어야 할지 미리 확인해보기 위해 만든 **더미(mock) API**입니다.
DB/세션 연동은 아직 없고 하드코딩된 값만 내려줍니다.

- 3주차 개발범위(SFR-035-09, `docs/project/포인트충전-전환-요구사항.md`)의
  "홈페이지 충전(웹뷰, 글로벌)" 화면과 관련된 작업입니다.

## 만든 것
- 패키지: `hmmbl.pe.peb` (PE=선불충전, 기존 `pea`는 자동충전/OTC라 다음 서브코드 `peb`로 새로 만듦)
- `hmmbl/pe/peb/web/PEBChargeController.java`
  - `GET /pe/peb/chargeMethods.nhd` — 충전방법 화면 초기 로딩용 더미 데이터
  - 로컬 Next.js 개발서버(`http://localhost:3000`)에서 바로 호출해볼 수 있게
    `@CrossOrigin(origins = "http://localhost:3000")` 를 임시로 열어둠 (운영 배포 금지, 프로토타입 전용)
- `hmmbl/pe/peb/service/PEBChargeService.java` / `service/impl/PEBChargeServiceImpl.java`
  - 최대충전금액(500,000P), 충전단위(1,000P), 충전방법 4종(퀵계좌이체/신용카드/카카오페이/네이버페이) + 혜택 문구를 하드코딩해서 반환
- `hmmbl/pe/peb/vo/PEBChargeResVO.java` — 응답 DTO (`ChargeMethods`, `PaymentMethod`)

## 실행/확인 방법
```bash
mvn cargo:run   # http://localhost:8080/mmall
curl http://localhost:8080/mmall/pe/peb/chargeMethods.nhd
```
응답은 `hmfrnt.web.ResultData` 포맷(`{ result, message, data }`)을 따릅니다.

## 다음에 이어서 할 일 (예상)
- [ ] `maxChargeAmount`를 회원별 보유한도 조회 쿼리로 교체 (MyBatis Mapper 추가 필요)
- [ ] `paymentMethods`를 코드성 테이블/정책 설정값 조회로 교체
- [ ] "H.Point 모바일 상품권" 카드용 API 추가 — 발행사 탭(나이스정보통신/갤럭시아머니트리/기프티콘)별
      판매처 문구, 인증번호 입력 필요 여부, 상품권 번호 검증 API. Next.js 쪽은 이미 이 구조를
      가정하고 화면만 만들어둔 상태(`src/components/charge-confirm-popup.tsx`의
      `GiftCardChargeRequest` 타입 참고)
- [ ] "잔돈 적립 서비스" / "현대백화점 상품권" 카드는 안내 텍스트만 있는 화면이라 별도 API 필요
      여부부터 확인
- [ ] 로컬 전용 `@CrossOrigin`을 실제 연동 단계에서는 게이트웨이/프록시 설정으로 대체
