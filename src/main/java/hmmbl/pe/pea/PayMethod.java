package hmmbl.pe.pea;

import lombok.Getter;

/**
 * 결제수단 enum 정의.
 */
@Getter
public enum PayMethod {

    TRANSFER("TRANSFER", "96", "107101", "transfer", PropertyGroup.SIMP),
    CARD("CARD", "01", "107001", "card", PropertyGroup.CARD),
    KAKAOPAY("KAKAOPAY", "10", "107002", "card", PropertyGroup.SIMP),
    NAVERPAY("NAVERPAY", "11", "107003", "card", PropertyGroup.SIMP),
    // 빌링(billing) 방식은 예약충전/자동충전이 같은 PG 연동(BILLING 그룹)을 쓰지만
    // PREP_CHRG_STLM_GBCD는 서로 다름(82/83) - 회사 실소스(PEAPrepPointDAO 캡처) 확인 결과.
    // 기존엔 BILL 하나로 뭉쳐서 82로만 둬서, 이 값을 쓰는 issueBillingKey/requestAutoCharge/
    // cancelAutoCharge(전부 자동충전 전용 메서드)가 실제로는 83을 써야 하는데 82를 쓰고 있었음(정정).
    BILL_RSV("BILL_RSV", "82", "107004", "billing", PropertyGroup.BILLING),   // 예약충전용 빌링
    BILL_AUTO("BILL_AUTO", "83", "107004", "billing", PropertyGroup.BILLING); // 자동충전용 빌링

    private final String code;
    private final String prepChrgStlmGbcd;
    private final String tranTypeRsnCd;
    private final String responseKey;
    private final PropertyGroup group;

    PayMethod(String code, String prepChrgStlmGbcd, String tranTypeRsnCd, String responseKey, PropertyGroup group) {
        this.code = code;
        this.prepChrgStlmGbcd = prepChrgStlmGbcd;
        this.tranTypeRsnCd = tranTypeRsnCd;
        this.responseKey = responseKey;
        this.group = group;
    }

    /**
     * 문자열(payMethod)로 enum을 찾는 유틸 메서드.
     */
    public static PayMethod of(String code) {
        for (PayMethod pm : values()) {
            if (pm.code.equalsIgnoreCase(code)) {
                return pm;
            }
        }
        throw new IllegalArgumentException("Unknown PayMethod: " + code);
    }

    /**
     * 중복되는 prefix를 묶어 놓은 inner enum.
     */
    @Getter
    public enum PropertyGroup {
        CARD("toss.pg.card"),
        SIMP("toss.pg.simp"),
        BILLING("toss.pg.billing");

        private final String prefix;

        PropertyGroup(String prefix) {
            this.prefix = prefix;
        }
    }

    public String getMidProperty() {
        return group.getPrefix() + ".mid";
    }

    public String getClientKeyProperty() {
        return group.getPrefix() + ".clientKey";
    }

    public String getSecretKeyProperty() {
        return group.getPrefix() + ".secretKey";
    }
}
