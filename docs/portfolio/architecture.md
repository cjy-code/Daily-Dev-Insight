# DailyDevInsight 아키텍처

> 목적: Notion과 README는 읽기 쉽게 유지하고, 아키텍처 상세는 GitHub 문서로 분리한다.
> Notion 요약: https://app.notion.com/p/DailyDevInsight-RSS-AI-3b8806eb2ec081d6be8fd464578b8f4e

## 시스템 요약

DailyDevInsight는 개발 뉴스 RSS를 수집하고, Oracle에 저장한 뒤, OpenAI 기반 일일 지식·일일 트렌드·주간 AI 인사이트 콘텐츠를 생성해 사용자 화면과 관리자 화면에 제공하는 Spring Boot + Thymeleaf SSR 서비스다.

크롤링과 AI 생성은 두 가지 경로로 실행된다.

- 관리자 수동 실행: 관리자 화면에서 크롤링, 일일 트렌드, 일일 지식, 주간 AI 인사이트 생성을 직접 실행한다.
- 예약 실행: 관리자가 설정한 크롤링 예약과 생성 예약을 스케줄러가 매분 확인하고, 실행 시각이 되면 크롤링 또는 일일 트렌드 → 일일 지식 생성을 자동 실행한다. 중복 생성 허용 옵션이 꺼져 있으면(기본값) 대상 날짜에 이미 일일 지식이 있을 때 생성과 LLM 호출을 건너뛴다. 주간 AI 인사이트는 예약 대상이 아니며 수동으로만 생성한다.

## 기술 스택

- Backend: Java 21, Spring Boot 3.2.0, Spring MVC, Spring Security, Spring Data JPA
- View: Thymeleaf SSR, Vanilla JavaScript, CSS
- Data: Oracle XE 21, Redis 7
- Crawling: RSS/XML 파싱, jsoup
- AI: OpenAI API, 로컬 개발용 Mock 클라이언트
- Build/Test: Gradle 8.2, JUnit 5

## 전체 흐름

```mermaid
flowchart LR
    RSS[RSS 피드] --> Crawler[크롤링 서비스]
    Crawler --> DB[(Oracle)]

    subgraph 관리자 워크플로우
        Admin[관리자 Controller/Service] -->|수동 실행| Crawler
        Scheduler[예약 실행 스케줄러<br/>매분 예약 조건 확인] -->|예약 크롤링| Crawler
        Admin -->|수동 실행| Trend[일일 트렌드 생성]
        Scheduler -->|예약 생성| Trend
        Trend <--> OpenAI[OpenAI API]
        Trend --> DB
        Admin -->|수동 실행| Knowledge[일일 지식 생성]
        Scheduler -->|트렌드 생성 후| Knowledge
        DB -->|대상 날짜 트렌드 조회| Knowledge
        Knowledge <--> OpenAI
        Knowledge --> DB
        Admin -->|수동 실행| Weekly[주간 AI 인사이트 생성]
        DB -->|최근 7일 Tech News 중 최신 최대 40건| Weekly
        Weekly <--> OpenAI
        Weekly --> DB
    end

    subgraph 사용자 워크플로우
        UserController[사용자 Controller/Service] -. 일부 조회 .-> Redis[(Redis Cache)]
        DB --> UserController
        UserController --> SSR[Thymeleaf SSR]
        SSR --> Browser[사용자 브라우저]
    end
```

## 계층 구조

- Controller는 요청을 받고 화면/응답 모델을 구성한다.
- Service는 비즈니스 규칙과 트랜잭션 경계를 담당한다.
- Repository는 영속성 접근을 분리한다.
- Entity는 저장 상태와 작은 도메인 상태 변경을 담당한다.
- 외부 RSS와 OpenAI 호출은 Service/Client 경계 뒤에 둔다.

관리자 화면도 DB에 직접 연결되지 않는다. 다른 화면과 마찬가지로 Controller와 Service 계층을 거쳐 데이터에 접근한다.

## 핵심 데이터 모델

```mermaid
erDiagram
    users ||--o{ insight_like : "user_id -> id"
    users ||--o{ insight_bookmark : "user_id -> id"
    users ||--o{ insight_comment : "user_id -> id"
    insight_comment |o--o{ insight_comment : "parent_comment_id -> id"

    users {
        bigint id PK
        varchar user_id
        varchar email
        varchar password
        varchar role
        varchar status
    }
    daily_knowledge {
        bigint id PK
        date knowledge_date
        varchar category
        varchar title
        clob summary
        clob detail
        bigint view_count
    }
    tech_news {
        bigint id PK
        date news_date
        varchar source
        varchar title
        varchar url
        bigint view_count
    }
    daily_trend_insight {
        bigint id PK
        date trend_date
        varchar keywords
        varchar summary
        int source_news_count
        boolean is_visible
    }
    weekly_ai_insight {
        bigint id PK
        date week_start_date
        date week_end_date
        clob summary
        clob trend_analysis
        clob developer_view
        int source_news_count
        boolean is_visible
        timestamp created_at
        timestamp updated_at
    }
    insight_like {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
    }
    insight_bookmark {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
    }
    insight_comment {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
        bigint parent_comment_id FK
        clob content
    }
```

주의할 점:

- `insight_like`, `insight_bookmark`, `insight_comment`는 `users`에 대한 실제 Oracle FK 제약을 가진다.
- `insight_comment.parent_comment_id`는 nullable 자기참조다. 최상위 댓글은 부모 댓글이 없다.
- `content_type + content_id`는 `daily_knowledge` 또는 `tech_news`를 가리키는 논리적 다형 참조다. 물리 FK는 아니다.
- `daily_trend_insight`는 `tech_news`와 저장된 FK 관계를 가지지 않는다. 날짜 기준 뉴스 조회 결과로 생성된 분석 결과만 저장한다.
- `weekly_ai_insight`도 `tech_news`와 FK 관계가 없다. 기준일 포함 최근 7일 뉴스 중 최신 최대 40건을 LLM 프롬프트에 넣어 분석하고, 결과를 주간 구간(`week_start_date`, `week_end_date`, 고유 인덱스)별로 저장한다. `source_news_count`는 프롬프트에 넣은 건수가 아니라 7일간 조회된 전체 뉴스 건수다. 같은 구간을 다시 생성하면 기존 행을 갱신한다. `is_visible`이 켜진 최신 인사이트가 사용자 화면에 노출된다.
- 예약·이력·프롬프트 템플릿 등 관리자 운영용 테이블은 이 다이어그램에서 생략했다.

## 일일 트렌드와 지식 생성 연결

일일 트렌드 기능은 서비스의 핵심 흐름을 연결한다.

```mermaid
flowchart TD
    A[대상 날짜의 Tech News 수집] --> B[일일 트렌드 생성]
    B --> C[DailyTrendInsight 저장]
    C --> D[관리자가 일일 지식 생성 화면 진입]
    D --> E[트렌드 참고 정보가 읽기 전용으로 표시]
    E --> F[트렌드가 있으면 LLM 프롬프트에 자동 반영]
    C --> S[예약 실행: 트렌드 생성 직후 일일 지식 생성]
    S --> F
    F --> G[DailyKnowledge 저장]
    G --> H[홈 피드에 콘텐츠 노출]
```

수동 생성과 예약 생성 모두 대상 날짜의 트렌드를 조회해 프롬프트에 반영한다. 예약 실행에서는 트렌드 생성이 실패해도 일일 지식 생성은 이어서 시도한다. 대상 날짜에 트렌드가 없으면 일일 지식 생성은 트렌드 없이 계속 동작한다. 운영 흐름은 유지하면서, 가능한 경우에는 RSS 뉴스와 AI 지식 콘텐츠의 연결을 강화하는 방식이다.

## 실행과 배포 메모

- Oracle과 Redis는 `docker compose up -d`로 로컬 실행할 수 있다.
- 애플리케이션 기본 포트는 `9090`이다.
- OpenAI 키는 환경 변수로 주입하며 저장소에 커밋하지 않는다.
- 현재 공개 회원가입은 열려 있지 않다.
- OpenAI 호출은 관리자 수동 실행과 관리자가 설정한 예약 실행 경로에만 있으므로, 일반 방문자가 페이지 조회만으로 OpenAI 비용을 발생시키지는 않는다. 예약 실행은 LLM 호출 전에 실행 기록을 남겨, 실패해도 다음 예약 시각까지 재시도하지 않아 비용이 늘어나지 않는다(단일 인스턴스 기준).

로컬 실행 방법과 환경 변수는 루트 [README](../../README.md)를 참고한다.

## 알려진 아키텍처 한계

- 부하 테스트와 Oracle 실행계획 검증이 아직 완료되지 않았다.
- 크롤링 중복 방지는 JVM-local 범위라 다중 인스턴스 배포를 커버하지 못한다.
- 예약 실행은 실행 조건 확인과 실행 기록 갱신 사이에 분산 잠금이나 원자적 선점이 없어, 다중 인스턴스에서는 같은 예약이 여러 노드에서 실행되어 OpenAI가 중복 호출될 수 있다.
- SSRF 방어 이후에도 DNS 리바인딩 잔여 위험이 남아 있다.
- LLM 타임아웃, 재시도, 프롬프트 인젝션 방어는 후속 작업이 필요하다.
- 일일 지식 생성은 트렌드 참조 ID(`generation_history.used_trend_id`)는 저장하지만, 트렌드 본문 전체를 불변 스냅샷으로 저장하지 않는다.
