package danhvu.example.identity_service.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthenticationRequest {
    @NotBlank(message = "INVALID_INPUT")
    private String username;
    @NotBlank(message = "INVALID_INPUT")
    private String password;
}
