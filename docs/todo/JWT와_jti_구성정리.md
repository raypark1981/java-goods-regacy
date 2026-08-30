# JWT와 JWT ID(jti) 구성 및 사용 흐름 정리

## 1. JWT 의미

JWT는 **JSON Web Token**의 약자입니다.

쉽게 말하면 **서버가 발급하고, 클라이언트가 다시 서버에 제출하는 JSON 기반 토큰**입니다.

JWT는 보통 인증 정보나 검증이 필요한 값을 담고, 서버는 서명을 통해 토큰이 발급 이후 변조되지 않았는지 확인합니다.

예를 들어 결제나 바코드/OTC 같은 일회성 인증 흐름에서는 다음과 같은 용도로 사용할 수 있습니다.

```text
서버가 검증한 정보로 JWT 발급
→ 프론트가 JWT 보관
→ 이후 API 호출 시 JWT 재전송
→ 서버가 JWT 검증
→ 정상 토큰이면 처리
```

## 2. JWT 기본 구조

JWT는 점(`.`)으로 구분된 3개의 문자열로 구성됩니다.

```text
Header.Payload.Signature
```

예시 형태:

```text
eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ1c2VySWQiOiIxMjM0NSIsImFtb3VudCI6MTAwMDAsImV4cCI6MTc4NzQ2MDAwMCwianRpIjoiQThGM0s5MVgifQ.signature
```

각 부분의 의미는 다음과 같습니다.

```text
Header
→ JWT 타입과 서명 알고리즘 정보

Payload
→ 실제로 담고 싶은 데이터

Signature
→ Header와 Payload가 변조되지 않았는지 검증하기 위한 서명값
```

## 3. Header 예시

Header에는 보통 토큰 타입과 서명 알고리즘이 들어갑니다.

```json
{
  "alg": "HS256",
  "typ": "JWT"
}
```

의미:

```text
alg = 서명 알고리즘
typ = 토큰 타입
```

`HS256` 방식이라면 서버가 가지고 있는 `Secret Key`로 서명합니다.

## 4. Payload 예시

Payload에는 서버가 토큰에 담고 싶은 정보가 들어갑니다.

예:

```json
{
  "userId": "12345",
  "amount": 10000,
  "exp": 1787460000,
  "jti": "A8F3K91X"
}
```

각 값의 의미:

```text
userId
→ 사용자 식별값

amount
→ 결제 금액 등 서버가 검증한 값

exp
→ 만료시간

jti
→ JWT ID, 토큰 하나를 식별하는 고유 ID
```

중요한 점:

```text
Payload는 암호화된 값이 아닙니다.
Base64URL 인코딩된 값이라 누구나 디코딩해서 볼 수 있습니다.
```

따라서 비밀번호, 카드번호 같은 민감정보는 Payload에 넣으면 안 됩니다.

## 5. Signature 의미

Signature는 JWT가 발급된 이후 변조되지 않았는지 확인하기 위한 값입니다.

생성 개념:

```text
Base64URL(Header) + "." + Base64URL(Payload) + Secret Key
        ↓
Signature 생성
```

최종 JWT:

```text
Base64URL(Header).Base64URL(Payload).Signature
```

서버가 JWT를 다시 받으면 다음처럼 검증합니다.

```text
받은 Header + 받은 Payload + 서버의 Secret Key
        ↓
Signature 다시 계산
        ↓
JWT 안에 들어있는 Signature와 비교
```

비교 결과:

```text
일치
→ 발급 이후 Header/Payload가 변조되지 않음

불일치
→ 누군가 Payload 등을 변경했을 가능성 있음
→ 거부
```

예를 들어 Payload의 금액을 사용자가 임의로 바꾸면 Signature가 맞지 않게 됩니다.

```text
원래 amount = 10000
조작 amount = 1000000

Payload가 바뀌었기 때문에
서버가 다시 계산한 Signature와 기존 Signature가 달라짐
```

## 6. exp 의미

`exp`는 JWT의 만료시간입니다.

예:

```json
{
  "exp": 1787460000
}
```

서버는 JWT를 받으면 다음처럼 확인합니다.

```text
JWT 서명 검증
→ Payload의 exp 확인
→ 현재 시간이 exp보다 이전인지 확인
→ 만료 전이면 통과
→ 만료 후이면 거부
```

`exp`는 Payload 안에 있어도 됩니다.

이유:

```text
exp도 Payload의 일부이고,
Payload는 Signature 생성 대상에 포함되기 때문입니다.
```

누군가 `exp`를 5분 뒤에서 10년 뒤로 바꾸면 Payload가 변경되므로 Signature 검증에 실패합니다.

## 7. jti 의미

`jti`는 **JWT ID**입니다.

JWT 토큰 하나하나를 구분하기 위한 고유 ID입니다.

예:

```json
{
  "jti": "A8F3K91X"
}
```

보통 UUID나 난수 문자열로 만듭니다.

Java 예:

```java
String jti = UUID.randomUUID().toString();
```

정리하면:

```text
JWT
→ 토큰 전체

jti
→ 그 JWT 하나를 식별하는 고유 ID
```

## 8. jti를 1회용으로 사용하는 방법

JWT 자체는 서명 검증과 만료시간 검증은 가능하지만, 한 번 사용했는지 여부는 JWT만 보고는 알 수 없습니다.

그래서 1회용 처리가 필요하면 `jti`를 서버에 저장해서 관리합니다.

예:

```text
JWT 발급 시
→ jti = A8F3K91X 생성
→ JWT Payload에 jti 포함
→ Redis 또는 DB에 jti 저장
```

JWT 사용 시:

```text
JWT 검증
→ Payload에서 jti 추출
→ Redis 또는 DB에서 jti 상태 확인
→ 사용 가능한 jti면 정상 처리
→ 처리 성공 후 사용 완료 처리
```

## 9. Redis로 jti 관리하는 방식

Redis는 메모리 기반 저장소입니다.

짧은 시간만 필요한 일회용 토큰, 인증코드, jti 관리에 자주 사용합니다.

발급 시:

```text
jti = A8F3K91X
TTL = 300초

Redis에 저장
KEY: A8F3K91X
VALUE: 사용가능
TTL: 300초
```

사용 시:

```text
JWT 수신
→ Signature 검증
→ exp 검증
→ jti 추출
→ Redis에 jti 존재 여부 확인
```

처리:

```text
Redis에 jti 있음
→ 아직 사용 가능한 토큰
→ 정상 처리
→ 처리 성공 후 Redis에서 jti 삭제

Redis에 jti 없음
→ 만료되었거나 이미 사용된 토큰
→ 거부
```

Redis 방식 흐름:

```text
JWT 발급
→ jti 저장
→ JWT 사용
→ jti 확인
→ 성공 처리
→ jti 삭제
→ 같은 JWT 재사용 시 jti 없음
→ 거부
```

## 10. TTL 의미

TTL은 **Time To Live**의 약자입니다.

뜻은 **데이터가 살아있는 시간**, 즉 유효기간입니다.

예:

```text
jti = A8F3K91X
TTL = 300초
```

의미:

```text
Redis에 jti 저장
→ 5분 동안 존재
→ 5분 지나면 Redis가 자동 삭제
```

JWT의 `exp`가 5분 뒤라면 Redis의 jti TTL도 5분 정도로 맞추는 방식이 자연스럽습니다.

## 11. DB로 jti 관리하는 방식

DB로 관리할 경우에는 삭제보다 상태값을 남기는 방식이 많이 사용됩니다.

예:

```text
JTI        USER_ID    USED_YN    EXPIRES_AT
A8F3K91X   12345      N          2026-08-23 14:10:00
```

사용 성공 후:

```text
JTI        USER_ID    USED_YN    EXPIRES_AT
A8F3K91X   12345      Y          2026-08-23 14:10:00
```

DB 방식 검증:

```text
jti가 존재하는가?
→ 만료되지 않았는가?
→ USED_YN = N 인가?
→ 정상 처리 후 USED_YN = Y 로 변경
```

장점:

```text
사용 이력을 남길 수 있음
장애 추적이 쉬움
결제/인증 같은 중요한 업무에서 감사 추적에 유리함
```

## 12. Redis와 DB 비교

```text
Redis
→ 빠름
→ TTL로 자동 삭제 가능
→ 짧게 쓰고 버리는 데이터에 적합
→ 메모리 사용

DB
→ 이력 관리에 좋음
→ 사용 여부 플래그 관리 가능
→ 결제/정산/감사 추적에 유리
→ Redis보다 상대적으로 무거움
```

간단한 일회용 인증이면 Redis가 편합니다.

결제처럼 추적이 중요한 업무라면 DB에 이력을 남기는 방식도 검토하는 것이 좋습니다.

## 13. 전체 흐름도

```text
[1. 프론트]
토큰 발급 요청
예) 주문번호, 사용자 정보 전달

        ↓

[2. 서버]
요청값 검증
DB 기준으로 금액/사용자/주문정보 확인

        ↓

[3. 서버]
Payload 생성

{
  "userId": "12345",
  "amount": 10000,
  "exp": 1787460000,
  "jti": "A8F3K91X"
}

        ↓

[4. 서버]
Secret Key로 JWT 서명

Header.Payload.Signature

        ↓

[5. 서버]
jti를 Redis 또는 DB에 저장

Redis:
A8F3K91X 저장, TTL 5분

DB:
A8F3K91X, USED_YN = N 저장

        ↓

[6. 서버 → 프론트]
JWT 반환

        ↓

[7. 프론트]
JWT 보관

        ↓

[8. 프론트 → 서버]
이후 API 호출 시 JWT 재전송

        ↓

[9. 서버]
JWT Signature 검증

정상:
→ 다음 단계

비정상:
→ 거부

        ↓

[10. 서버]
exp 만료시간 검증

만료 전:
→ 다음 단계

만료 후:
→ 거부

        ↓

[11. 서버]
jti 검증

Redis:
→ jti가 존재하는지 확인

DB:
→ jti 존재 여부, USED_YN 확인

        ↓

[12. 서버]
정상 처리

Redis:
→ 처리 성공 후 jti 삭제

DB:
→ 처리 성공 후 USED_YN = Y 변경

        ↓

[13. 재사용 시도]
같은 JWT 재전송

Redis:
→ jti 없음
→ 거부

DB:
→ USED_YN = Y
→ 거부
```

## 14. 간단한 예제 JSON

### 토큰 발급 요청 예

```json
{
  "orderId": "ORDER_202608230001"
}
```

### 서버가 내부적으로 생성하는 Payload 예

```json
{
  "userId": "12345",
  "orderId": "ORDER_202608230001",
  "amount": 10000,
  "exp": 1787460000,
  "jti": "A8F3K91X"
}
```

### 토큰 발급 응답 예

```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ1c2VySWQiOiIxMjM0NSIsImFtb3VudCI6MTAwMDAsImV4cCI6MTc4NzQ2MDAwMCwianRpIjoiQThGM0s5MVgifQ.signature",
  "expiresIn": 300
}
```

### 토큰 사용 요청 예

```json
{
  "token": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJ1c2VySWQiOiIxMjM0NSIsImFtb3VudCI6MTAwMDAsImV4cCI6MTc4NzQ2MDAwMCwianRpIjoiQThGM0s5MVgifQ.signature"
}
```

## 15. 핵심 정리

```text
JWT
→ Header.Payload.Signature 구조의 토큰

Header
→ 알고리즘과 토큰 타입 정보

Payload
→ userId, amount, exp, jti 같은 데이터

Signature
→ Payload가 변조되지 않았는지 확인하는 서명값

Secret Key
→ 서버만 알고 있어야 하는 서명 키

exp
→ 토큰 만료시간

jti
→ JWT ID, 토큰 하나를 구분하는 고유 ID

1회용 처리
→ jti를 Redis 또는 DB에 저장해서 사용 여부 관리

Redis 방식
→ jti 저장 후 TTL 만료 또는 사용 성공 시 삭제

DB 방식
→ jti 저장 후 사용 성공 시 USED_YN = Y 처리
```

결론:

```text
JWT는 서버가 서명해서 발급한 토큰이고,
jti는 그 JWT 하나를 구분하는 고유 ID입니다.

JWT를 1회용으로 쓰고 싶다면
jti를 Redis나 DB에 저장해두고,
토큰 사용 시 jti를 확인한 뒤
성공하면 삭제하거나 사용 완료 처리하면 됩니다.
```

## 16. TODO — 나중에 만들 API

- [ ] JWT 발급 API
- [ ] JWT 검증 API

[OTC바코드_API_구성정리.md](OTC바코드_API_구성정리.md)의 OTC 발급/검증 구조와 개념이 거의 동일하다 (OTC ≈ jti, 둘 다 1회용 식별값을 서버에 저장해두고 검증 시점에 사용여부를 확인하는 패턴). OTC 바코드 API를 JWT 기반으로 다시 설계할지, 아니면 단순 랜덤 문자열(OTC) 방식으로 갈지는 별도 결정 필요.
