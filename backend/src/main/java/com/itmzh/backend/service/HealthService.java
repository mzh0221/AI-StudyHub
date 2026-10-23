package com.itmzh.backend.service;

import com.itmzh.backend.dto.HealthResponse;
import org.springframework.stereotype.Service;

@Service
public class HealthService {

    public HealthResponse checkHealth() {
        return new HealthResponse("UP", "AI-StudyHub");
    }
}