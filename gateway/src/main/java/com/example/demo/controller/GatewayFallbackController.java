package com.example.demo.controller;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GatewayFallbackController {
    
    @RequestMapping("/fallback/storage")
    public ResponseEntity<ProblemDetail> storageFallBack()
    {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "File storage service is temporarily unavailable. Please retry later."
        );

        problem.setTitle("Storage Service Unavailable");
        problem.setType(URI.create(
                "https://example.com/problems/storage-service-unavailable"
        ));
        problem.setProperty("code", "STORAGE_SERVICE_UNAVAILABLE");

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(problem);
    }
}
