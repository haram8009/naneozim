package com.naneozim.view.api;

import com.naneozim.openapi.ViewApi;
import org.springframework.web.bind.annotation.RestController;

// 껍데기: 메서드는 생성된 ViewApi의 기본 구현(501)을 그대로 쓴다. 구현하면서 하나씩 덮어쓴다
@RestController
public class ViewController implements ViewApi {}
