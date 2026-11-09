package hmmbl.pe.peb.service.impl;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 로컬 개발용 StringRedisTemplate. 충전 인증 서비스가 StringRedisTemplate 을 주입받는데, 이 프로젝트에는 Redis 설정이 없어서 만들어 둔다.
 *
 * <p>※ 회사 프로젝트에는 복사하지 말 것. 거기에는 이미 StringRedisTemplate 빈이 있어서 두 개가 되면 주입이 모호해진다.
 *
 * <p>주소는 JVM 옵션 {@code -Dredis.host=... -Dredis.port=...} (환경변수 REDIS_HOST / REDIS_PORT), 없으면 localhost:6379.
 * 연결은 실제로 Redis 를 쓰는 순간에 맺으므로, Redis 가 없어도 서버 시작은 막히지 않는다. (충전 인증 API 를 호출할 때만 오류)
 */
@Configuration
public class PEBLocalRedisConfig {

    @Bean(destroyMethod = "destroy")
    public LettuceConnectionFactory pebLocalRedisConnectionFactory(Environment env) {
        String host = env.getProperty("redis.host", "localhost");
        int port = Integer.parseInt(env.getProperty("redis.port", "6379"));
        return new LettuceConnectionFactory(new RedisStandaloneConfiguration(host, port));
    }

    @Bean
    public StringRedisTemplate pebLocalStringRedisTemplate(LettuceConnectionFactory pebLocalRedisConnectionFactory) {
        return new StringRedisTemplate(pebLocalRedisConnectionFactory);
    }
}
