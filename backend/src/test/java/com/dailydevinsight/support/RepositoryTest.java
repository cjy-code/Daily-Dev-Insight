package com.dailydevinsight.support;

import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Repository 슬라이스 테스트 공통 설정입니다.
 * - @DataJpaTest가 운영 Oracle 대신 내장 H2로 DataSource를 바꾼다.
 * - application.yml의 ddl-auto=none을 덮어써 엔티티 기준으로 스키마를 만든다.
 * - 각 테스트는 트랜잭션 안에서 실행되고 끝나면 롤백된다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false"
})
public @interface RepositoryTest {
}
