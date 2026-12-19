package com.shanyangcode.infinitechatagent.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class LocalAccess {
  static void check(HttpServletRequest request) {
    String origin = request.getHeader("Origin");
    if (!"1".equals(request.getHeader("X-Zhishu-Local"))
        || !request.getRemoteAddr().matches("127\\.0\\.0\\.1|::1|0:0:0:0:0:0:0:1")
        || (origin != null && !origin.matches("http://(127\\.0\\.0\\.1|localhost):[0-9]+")))
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅允许本机访问");
  }
}
