package com.steamhub.controller;

import com.steamhub.client.SteamClient;
import com.steamhub.config.SteamProperties;
import com.steamhub.entity.PO.AppUser;
import com.steamhub.mapper.AppUserMapper;
import com.steamhub.service.UserAuthService;
import com.steamhub.service.impl.SteamLoginServiceImpl;
import com.steamhub.util.UserTokenService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Steam 登录回调流程测试：验证域名/IP 访问时 OpenID 回调地址、realm 与登录后跳转都跟随当前请求来源。
 */
class SteamLoginFlowTest {

    /** 线上自定义域名 */
    private static final String DOMAIN = "devilux-1.japaneast.cloudapp.azure.com";

    /** 线上公网 IP */
    private static final String SERVER_IP = "20.40.97.198";

    /** Steam 配置，使用默认的 OpenID 地址 */
    private SteamProperties properties;

    /** 使用真实 SteamClient 的登录流程 MockMvc */
    private MockMvc mockMvc;

    /**
     * 组装控制器、SteamLoginService 与真实 SteamClient，不启动 Spring 容器。
     * 请求参数：无
     * 返回参数：无
     */
    @BeforeEach
    void setUp() {
        properties = new SteamProperties();
        SteamClient steamClient = new SteamClient(properties, null);
        SteamLoginServiceImpl loginService = new SteamLoginServiceImpl(
                steamClient, mock(AppUserMapper.class),
                mock(UserTokenService.class), mock(UserAuthService.class));
        AuthController controller = new AuthController(loginService, mock(UserAuthService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    /**
     * 通过域名发起登录时，OpenID 回调地址与 realm 必须仍使用该域名，不能落到固定配置或 IP。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void loginFromDomainUsesDomainForReturnToAndRealm() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/steam/login")
                        .contextPath("/api")
                        .with(publicRequest("http", DOMAIN, 80)))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        Map<String, String> query = parseQuery(location);
        Cookie stateCookie = result.getResponse().getCookie("sgh_oid_state");
        assertThat(stateCookie).isNotNull();
        assertThat(query.get("openid.return_to"))
                .isEqualTo("http://" + DOMAIN + "/api/auth/steam/callback?state=" + stateCookie.getValue());
        assertThat(query.get("openid.realm")).isEqualTo("http://" + DOMAIN);
    }

    /**
     * 通过公网 IP 发起登录时，OpenID 回调地址与 realm 应使用该 IP 及其端口。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void loginFromIpUsesIpForReturnToAndRealm() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/steam/login")
                        .contextPath("/api")
                        .with(publicRequest("http", SERVER_IP, 80)))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        Map<String, String> query = parseQuery(result.getResponse().getHeader("Location"));
        Cookie stateCookie = result.getResponse().getCookie("sgh_oid_state");
        assertThat(stateCookie).isNotNull();
        assertThat(query.get("openid.return_to"))
                .isEqualTo("http://" + SERVER_IP + "/api/auth/steam/callback?state=" + stateCookie.getValue());
        assertThat(query.get("openid.realm")).isEqualTo("http://" + SERVER_IP);
    }

    /**
     * 回调失败时应跳回当前访问域名的前端页面，而不是配置中写死的其他地址。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void callbackFailureRedirectsToSameOriginLibrary() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/steam/callback")
                        .contextPath("/api")
                        .param("openid.mode", "id_res")
                        .param("state", "stale-state")
                        .with(publicRequest("http", DOMAIN, 80)))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(result.getResponse().getHeader("Location"))
                .isEqualTo("http://" + DOMAIN + "/me/library?login=fail");
    }

    /**
     * 回调成功时应留在当前访问域名并跳转到游戏库，同时下发会话 Cookie。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void callbackSuccessRedirectsToSameOriginLibrary() throws Exception {
        SteamClient steamClient = mock(SteamClient.class);
        AppUserMapper appUserMapper = mock(AppUserMapper.class);
        UserTokenService userTokenService = mock(UserTokenService.class);
        UserAuthService userAuthService = mock(UserAuthService.class);
        AppUser existing = new AppUser();
        existing.setId(7L);
        existing.setSteamId("76561198000000000");
        when(steamClient.verifyAssertion(anyMap())).thenReturn(SteamClient.AssertionResult.VALID);
        when(steamClient.extractSteamId(any())).thenReturn("76561198000000000");
        when(steamClient.fetchPlayerSummary("76561198000000000")).thenReturn(null);
        when(appUserMapper.selectOne(any())).thenReturn(existing);
        when(userTokenService.issue(7L, "76561198000000000")).thenReturn("jwt-token");
        SteamLoginServiceImpl loginService = new SteamLoginServiceImpl(
                steamClient, appUserMapper, userTokenService, userAuthService);
        AuthController controller = new AuthController(loginService, userAuthService);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        MvcResult result = mvc.perform(get("/api/auth/steam/callback")
                        .contextPath("/api")
                        .param("openid.mode", "id_res")
                        .param("state", "state-1")
                        .param("openid.claimed_id", "https://steamcommunity.com/openid/id/76561198000000000")
                        .cookie(new Cookie("sgh_oid_state", "state-1"))
                        .with(publicRequest("http", DOMAIN, 80)))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(result.getResponse().getHeader("Location"))
                .isEqualTo("http://" + DOMAIN + "/me/library?login=ok");
        verify(userAuthService).writeCookie(any(), eq("jwt-token"));
    }

    /**
     * 为 MockMvc 请求设置浏览器实际访问的协议、主机名与端口。
     * 请求参数：scheme —— 协议，http 或 https；host —— 主机名或 IP，非空；port —— 端口，正整数
     * 返回参数：把公开地址写入请求的 RequestPostProcessor
     */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor publicRequest(
            String scheme, String host, int port) {
        return request -> {
            request.setScheme(scheme);
            request.setServerName(host);
            request.setServerPort(port);
            return request;
        };
    }

    /**
     * 解析完整 URL 的查询参数并做 URL 解码。
     * 请求参数：url —— 完整地址，非空且包含查询串
     * 返回参数：查询参数名到解码后值的映射，保留出现顺序
     */
    private static Map<String, String> parseQuery(String url) {
        Map<String, String> params = new LinkedHashMap<>();
        String rawQuery = URI.create(url).getRawQuery();
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            String name = URLDecoder.decode(pair.substring(0, separator), StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
            params.put(name, value);
        }
        return params;
    }
}
