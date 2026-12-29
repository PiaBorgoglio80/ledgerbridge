package com.ledgerbridge.bank;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/demo")
public class DemoController {
    private final DemoService demo;
    public DemoController(DemoService demo) { this.demo=demo; }
    @PostMapping("/sessions")
    ResponseEntity<DemoService.Session> start() { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(demo.start()); }
}
