package com.dailydevinsight.config;

import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 실제로 기동된 Actuator 관리 포트를 보관합니다.
 * 설정값(management.server.port)은 0(랜덤)일 수 있으므로, 관리 서버 기동 이벤트에서 실제 포트를 받아 둡니다.
 * 관리 포트가 분리되지 않은 경우 -1을 유지하며, 이때 Actuator 요청은 모두 거부됩니다.
 */
@Component
public class ManagementPortHolder implements ApplicationListener<WebServerInitializedEvent> {

    private static final String MANAGEMENT_NAMESPACE = "management";
    private static final int UNKNOWN_PORT = -1;

    private final AtomicInteger port = new AtomicInteger(UNKNOWN_PORT);

    /**
     * @date 2026-12-10
     * @desc 관리 서버(자식 컨텍스트)가 기동되면 실제 포트를 저장합니다.
     */
    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        if (MANAGEMENT_NAMESPACE.equals(event.getApplicationContext().getServerNamespace())) {
            port.set(event.getWebServer().getPort());
        }
    }

    /**
     * @date 2026-12-10
     * @desc 요청이 들어온 로컬 포트가 관리 포트인지 확인합니다.
     */
    public boolean isManagementPort(int localPort) {
        int managementPort = port.get();
        return managementPort > 0 && managementPort == localPort;
    }
}
