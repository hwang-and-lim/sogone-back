package org.example.sogone.admin.sanction;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LiftRequest(@NotBlank @Size(max = 300) String reason) {
}
