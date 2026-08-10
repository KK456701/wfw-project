package com.shanyan.common.interceptor;

import com.shanyan.common.exception.ForbiddenException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InternalAuthInterceptorTest {

    private static final String SECRET = "test-only-internal-secret-32-bytes-minimum";

    @Test
    void acceptsMatchingInternalSecret() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Internal-Secret", SECRET);

        assertTrue(new InternalAuthInterceptor(SECRET).preHandle(
                request, new MockHttpServletResponse(), new Object()));
    }

    @Test
    void rejectsMissingInternalSecret() {
        assertThrows(ForbiddenException.class,
                () -> new InternalAuthInterceptor(SECRET).preHandle(
                        new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()));
    }
}
