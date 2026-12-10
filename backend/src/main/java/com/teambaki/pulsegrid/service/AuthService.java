package com.teambaki.pulsegrid.service;

import com.teambaki.pulsegrid.dto.AuthDtos.AuthResponse;
import com.teambaki.pulsegrid.dto.AuthDtos.LoginRequest;
import com.teambaki.pulsegrid.dto.AuthDtos.RegisterRequest;
import com.teambaki.pulsegrid.entity.Role;
import com.teambaki.pulsegrid.entity.User;
import com.teambaki.pulsegrid.repository.UserRepository;
import com.teambaki.pulsegrid.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase();
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        // New public signups always receive RESPONDER role; elevated roles are admin-assigned.
        User saved = userRepository.save(
            new User(req.name().trim(), normalizedEmail, passwordEncoder.encode(req.password()), Role.RESPONDER)
        );
        String token = jwtService.generateToken(saved.getId(), saved.getEmail(), saved.getRole());
        return new AuthResponse(token, saved.getEmail(), saved.getName(), saved.getRole());
    }

    public AuthResponse login(LoginRequest req) {
        String normalizedEmail = req.email().trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());
        return new AuthResponse(token, user.getEmail(), user.getName(), user.getRole());
    }
}
