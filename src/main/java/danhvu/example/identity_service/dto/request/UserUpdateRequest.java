package danhvu.example.identity_service.dto.request;

import java.util.Date;
import java.util.List;

import danhvu.example.identity_service.validator.DobConstraint;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserUpdateRequest {
    @Pattern(regexp = "(?s).*\\S.*", message = "USERNAME_INVALID")
    @Size(min = 4, max = 50, message = "USERNAME_INVALID")
    private String username;
    @Email(message = "INVALID_EMAIL")
    private String email;
    @Size(max = 20, message = "INVALID_INPUT")
    private String phoneNumber;
    @Pattern(regexp = "(?s).*\\S.*", message = "INVALID_PASSWORD")
    @Size(min = 8, max = 72, message = "INVALID_PASSWORD")
    private String password;
    @DobConstraint(min = 10, message = "INVALID_DOB")
    private Date dob;
    private List<String> roles;
}
