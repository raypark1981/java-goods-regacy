package hmmbl.openapi.ordersheet.service;

import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiReq;
import hmmbl.openapi.ordersheet.vo.OrderSheetOpenApiResVO;

public interface OrderSheetOpenApiService {

    /**
     * client id/secret 검증과 참여사ID 일치 확인을 한 뒤,
     * hmmbl 내부 참여사 주문서 연동정보 조회 API를 호출한다.
     */
    OrderSheetOpenApiResVO.Info getOrderSheetInfo(String clientId, String clientSecret,
            OrderSheetOpenApiReq.Info reqVO) throws Exception;
}
