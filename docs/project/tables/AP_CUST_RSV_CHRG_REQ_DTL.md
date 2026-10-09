# AP_CUST_RSV_CHRG_REQ_DTL (고객 예약 충전 신청 내역)

> **테이블명 해석**: `AP`(승인) + `CUST`(고객) + `RSV`(예약) + `CHRG`(충전) + `REQ`(신청/요청) + `DTL`(상세/내역)  
> **기본 설명**: 승인 업무에서 고객의 예약충전 신청 상세 내역을 관리하는 테이블

> **구분**: 신규 테이블  
> **업무**: PE (선불충전)  
> **용도**: 고객 예약 충전 신청 조건 및 계좌 충전 금액 관리

## 컬럼 정의

| 순번 | Key | 컬럼명 | 설명 | Type | Nullable | 비고 |
|------|-----|--------|------|------|----------|------|
| 1 | PK | MCUST_NO | 통합고객번호 | VARCHAR2(10) | N | |
| 2 | PK | REQ_SEQ | 신청순번 | NUMBER | N | |
| 3 | | PTY1_ACNT_SEQ | 1순위계좌순번 | NUMBER | Y | |
| 4 | | PTY2_ACNT_SEQ | 2순위계좌순번 | NUMBER | Y | |
| 5 | | RSV_CHRG_MTHD_GBCD | 예약충전방법구분코드 | VARCHAR2(2) | N | |
| 6 | | RSV_CHRG_PRID_GBCD | 예약충전주기구분코드 | VARCHAR2(2) | Y | 01=매주, 02=매월 (`공통코드.md` 참조, 2026-09 실데이터로 정정됨) |
| 7 | | RSV_CHRG_DLU_GBCD | 예약충전일구분코드 | VARCHAR2(2) | Y | `CM_CD_MST`(CSF_CD='RSV_CHRG_DLU_GBCD') 참조: 01=일~07=토(요일, 일요일부터 시작), 08=말일, 09=직접입력 |
| 8 | | RSV_CHRG_DLU | 예약충전일 | VARCHAR2(2) | Y | 매월(`RSV_CHRG_PRID_GBCD='02'`) 전용, 1~31 (2026-10-07 규칙. 그 달에 없는 날은 말일에 실행). 매주는 비워야 함. 매월은 여러 건 등록 가능하고 같은 날짜끼리만 중복 (2026-10-08). `RSV_CHRG_DLU_GBCD` 08(말일)/09(직접입력)은 폐지 |
| 9 | | RSV_BSIC_AMT_GBCD | 예약기준금액구분코드 | VARCHAR2(2) | Y | |
| 10 | | RSV_BSIC_AMT | 예약기준금액 | NUMBER | N | |
| 11 | | RSV_CHRG_AMT | 예약충전금액 | NUMBER | N | 배치가 결제할 고정 금액. 2026-10-08 로컬 DB/코드를 실제 컬럼명(`ACNT_CHRG_AMT` 아님)에 맞춰 변경 |
| 12 | | DEL_YN | 삭제여부 | VARCHAR2(1) | Y | Y/N |
| 13 | | DEL_DTM | 삭제일시 | VARCHAR2(14) | Y | yyyyMMddHHmmss |
| 14 | | RGST_ID | 등록자ID | VARCHAR2(100) | N | |
| 15 | | RGST_IP | 등록자IP | VARCHAR2(50) | N | |
| 16 | | REG_DTM | 등록일시 | VARCHAR2(14) | N | yyyyMMddHHmmss |
| 17 | | CHGP_ID | 변경자ID | VARCHAR2(100) | N | |
| 18 | | CHGP_IP | 변경자IP | VARCHAR2(50) | N | |
| 19 | | CHG_DTM | 변경일시 | VARCHAR2(14) | N | yyyyMMddHHmmss |

---

## CREATE TABLE

```sql
CREATE TABLE AP_CUST_RSV_CHRG_REQ_DTL (
    MCUST_NO            VARCHAR2(10)  NOT NULL,  -- 통합고객번호
    REQ_SEQ             NUMBER        NOT NULL,  -- 신청순번
    PTY1_ACNT_SEQ       NUMBER        NULL,      -- 1순위계좌순번
    PTY2_ACNT_SEQ       NUMBER        NULL,      -- 2순위계좌순번
    RSV_CHRG_MTHD_GBCD  VARCHAR2(2)   NOT NULL,  -- 예약충전방법구분코드
    RSV_CHRG_PRID_GBCD   VARCHAR2(2)   NULL,      -- 예약충전주기구분코드
    RSV_CHRG_DLU_GBCD   VARCHAR2(2)   NULL,      -- 예약충전일구분코드
    RSV_CHRG_DLU        VARCHAR2(2)   NULL,      -- 예약충전일
    RSV_BSIC_AMT_GBCD   VARCHAR2(2)   NULL,      -- 예약기준금액구분코드
    RSV_BSIC_AMT        NUMBER        NOT NULL,  -- 예약기준금액
    RSV_CHRG_AMT        NUMBER        NOT NULL,  -- 예약충전금액
    DEL_YN              VARCHAR2(1)   NULL,      -- 삭제여부 (Y/N)
    DEL_DTM             VARCHAR2(14)  NULL,      -- 삭제일시 (yyyyMMddHHmmss)
    RGST_ID             VARCHAR2(100) NOT NULL,  -- 등록자ID
    RGST_IP             VARCHAR2(50)  NOT NULL,  -- 등록자IP
    REG_DTM             VARCHAR2(14)  NOT NULL,  -- 등록일시 (yyyyMMddHHmmss)
    CHGP_ID             VARCHAR2(100) NOT NULL,  -- 변경자ID
    CHGP_IP             VARCHAR2(50)  NOT NULL,  -- 변경자IP
    CHG_DTM             VARCHAR2(14)  NOT NULL,  -- 변경일시 (yyyyMMddHHmmss)
    CONSTRAINT PK_AP_CUST_RSV_CHRG_REQ_DTL PRIMARY KEY (MCUST_NO, REQ_SEQ)
);

COMMENT ON TABLE  AP_CUST_RSV_CHRG_REQ_DTL                    IS '고객 예약 충전 신청 내역';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.MCUST_NO            IS '통합고객번호';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.REQ_SEQ             IS '신청순번';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.PTY1_ACNT_SEQ       IS '1순위계좌순번';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.PTY2_ACNT_SEQ       IS '2순위계좌순번';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_CHRG_MTHD_GBCD  IS '예약충전방법구분코드';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_CHRG_PRID_GBCD   IS '예약충전주기구분코드';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_CHRG_DLU_GBCD   IS '예약충전일구분코드';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_CHRG_DLU        IS '예약충전일';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_BSIC_AMT_GBCD   IS '예약기준금액구분코드';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_BSIC_AMT        IS '예약기준금액';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RSV_CHRG_AMT        IS '예약충전금액';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.DEL_YN              IS '삭제여부';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.DEL_DTM             IS '삭제일시';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RGST_ID             IS '등록자ID';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.RGST_IP             IS '등록자IP';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.REG_DTM             IS '등록일시';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.CHGP_ID             IS '변경자ID';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.CHGP_IP             IS '변경자IP';
COMMENT ON COLUMN AP_CUST_RSV_CHRG_REQ_DTL.CHG_DTM             IS '변경일시';

-- REQ_SEQ 채번용 시퀀스
CREATE SEQUENCE AP_CUST_RSV_CHRG_REQ_DTL_SEQ
    START WITH 1
    INCREMENT BY 1
    NOCACHE;
```

---

## 조회 쿼리 예제

```sql
-- 전체 조회
SELECT * FROM AP_CUST_RSV_CHRG_REQ_DTL;

-- 특정 회원의 예약 충전 신청 내역 (삭제되지 않은 건만)
SELECT * FROM AP_CUST_RSV_CHRG_REQ_DTL WHERE MCUST_NO = 'TEST0001' AND (DEL_YN IS NULL OR DEL_YN != 'Y');
```
