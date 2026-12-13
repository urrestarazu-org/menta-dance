package com.menta.bff.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Form backing the administrator's name edit page ({@code /gestion/usuarios/{id}/editar}, #917).
 *
 * <p>The constraints are the ones of {@link CreateUserForm} and of {@code UpdateUserProfileRequest} in the Auth API
 * (names required and at most 100 characters), so the administrator gets Spanish field errors without a round
 * trip. The API stays authoritative. This is personal data of a third person: it is never logged.
 * </p>
 */
@Getter
@Setter
@NoArgsConstructor
public class UpdateUserProfileForm {

    @NotBlank(message = "Ingresá el nombre")
    @Size(max = 100, message = "El nombre no puede superar los 100 caracteres")
    private String firstName;

    @NotBlank(message = "Ingresá el apellido")
    @Size(max = 100, message = "El apellido no puede superar los 100 caracteres")
    private String lastName;

    /**
     * Creates the form filled with the current names.
     *
     * @param firstName the account's current first name
     * @param lastName  the account's current last name
     */
    public UpdateUserProfileForm(String firstName, String lastName) {
        this.firstName = firstName;
        this.lastName = lastName;
    }

    /**
     * Stores the first name without surrounding whitespace.
     *
     * @param firstName the submitted first name, possibly null
     */
    public void setFirstName(String firstName) {
        this.firstName = firstName == null ? null : firstName.strip();
    }

    /**
     * Stores the last name without surrounding whitespace.
     *
     * @param lastName the submitted last name, possibly null
     */
    public void setLastName(String lastName) {
        this.lastName = lastName == null ? null : lastName.strip();
    }
}
