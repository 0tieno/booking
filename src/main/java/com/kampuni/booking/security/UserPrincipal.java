package com.kampuni.booking.security;

import com.kampuni.booking.domain.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Adapter between the {@link User} domain object and Spring Security's
 * {@link UserDetails} contract.
 *
 * <p>Replaces the deprecated {@code org.springframework.security.core.userdetails.User}
 * convenience class that was removed in Spring Security 7.
 */
public record UserPrincipal(User user) implements UserDetails {

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }

    /** Passkey-only: no password credential stored. */
    @Override public String getPassword()  { return ""; }

    @Override public String getUsername()  { return user.getEmail(); }

    @Override public boolean isEnabled()   { return user.getStatus() ==
            com.kampuni.booking.domain.UserStatus.ACTIVE; }

    @Override public boolean isAccountNonLocked()      { return isEnabled(); }
    @Override public boolean isAccountNonExpired()     { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
}

