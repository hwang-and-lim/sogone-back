package org.example.sogone.recommendation.dto;

import jakarta.validation.constraints.NotNull;

public record ImpressionActionRequest(@NotNull ImpressionAction action) {
}
