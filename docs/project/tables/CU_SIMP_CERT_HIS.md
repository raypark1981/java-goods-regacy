# CU_SIMP_CERT_HIS (간편인증 이력)

> **구분**: 회사 기존 테이블 (이 프로젝트에서는 DDL을 만들지 않는다)  
> **용도**: 간편인증을 하면 **성공/실패와 상관없이 한 row가 들어간다**. 충전 인증(앱 푸시/QR)에서는 "인증 시작 후 3분 안에 이 고객의 row가 생겼는지"로 인증 완료를 판단한다.

## 컬럼 (SQL Developer 조회 결과 캡처에서 읽은 값. REG_DTM 외 타입/Nullable은 확인 필요)

| 컬럼명 | 설명 | 값 예시 / 비고 |
|--------|------|-------|
| SIMP_CERT_REQN_SEQ | 간편인증 요청 순번 | 23409 (인증 row 1건의 식별자. 충전 인증에서 "이 row는 이미 썼다" 표시에 사용) |
| MCUST_NO | 통합고객번호 | 0003911824 |
| SIMP_CERT_REQN_DT | 간편인증 요청일자 | 20261102 (날짜만) |
| CERT_TYPE_GBCD | 인증유형 구분코드 | `04` = 간편인증 |
| CERT_MTHD_GBCD | 인증방법 구분코드 | 12, 15 등 |
| CERT_PURPSE_GBCD | 인증목적 구분코드 | `32` = 자동충전_본인인증 |
| REQN_PATH_GBCD | 요청경로 구분코드 | 003 |
| RGST_ID | 등록자ID | IOS / AOS |
| RGST_IP | 등록자IP | |
| REG_DTM | 등록일시 | **VARCHAR2(14)**, yyyyMMddHHmmss (DB가 찍은 시각). 사용자 확인 완료 |
| CHGP_ID, CHGP_IP, CHG_DTM | 변경자 정보 | |

## 충전 인증에서 쓰는 조회 (PEBChargeAuthMapper.xml `selectSimpCertList`)

```sql
SELECT SIMP_CERT_REQN_SEQ, MCUST_NO, REG_DTM
  FROM CU_SIMP_CERT_HIS
 WHERE MCUST_NO = :mcustNo                    -- 반드시 이 고객 것만
   AND CERT_PURPSE_GBCD = '32'
   AND CERT_TYPE_GBCD   = '04'
   AND REG_DTM >= :startDtm                   -- 인증 시작 시각 (DB 시각)
   AND REG_DTM <= TO_CHAR(TO_DATE(:startDtm, 'YYYYMMDDHH24MISS') + :validSec / 86400, 'YYYYMMDDHH24MISS')
 ORDER BY REG_DTM ASC;
```

- 2초 간격으로 폴링하지만 인덱스 `IX_CU_SIMP_CERT_HIS_01`(`MCUST_NO`, 일반 인덱스)이 이미 있어서 그 고객의 row만 읽고 목적/유형/`REG_DTM`을 거른다. 복합 인덱스는 따로 만들 필요 없음. (사용자 확인 완료: PK는 `SIMP_CERT_REQN_SEQ`)
- `CERT_PURPSE_GBCD = '32'`는 자동충전 본인인증 코드다. 충전하기 전용 코드가 따로 있으면 `PEBChargeAuthServiceImpl.CERT_PURPSE_GBCD` 를 바꾼다.
