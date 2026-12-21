package hmfrnt.web;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * API 공통 응답 래퍼.
 * 운영에서 JSON API 응답 시 result / message / data 구조로 통일한다.
 */
public class ResultData<T> {

    private String result;   // SUCCESS / FAIL
    private String message;

    // 실패 응답 코드. 없으면 응답에서 뺀다(성공 응답과 코드 없는 실패 응답은 기존 형태 그대로).
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String code;
    private T      data;

    public static <T> ResultData<T> success(T data) {
        ResultData<T> vo = new ResultData<>();
        vo.result  = "SUCCESS";
        vo.message = "";
        vo.data    = data;
        return vo;
    }

    public static <T> ResultData<T> fail(String message) {
        ResultData<T> vo = new ResultData<>();
        vo.result  = "FAIL";
        vo.message = message;
        return vo;
    }

    public static <T> ResultData<T> fail(String code, String message) {
        ResultData<T> vo = fail(message);
        vo.code = code;
        return vo;
    }

    public String getCode()    { return code; }
    public String getResult()  { return result; }
    public String getMessage() { return message; }
    public T      getData()    { return data; }
}
