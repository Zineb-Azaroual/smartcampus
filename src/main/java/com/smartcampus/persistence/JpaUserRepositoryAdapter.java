package com.smartcampus.persistence;

import com.smartcampus.auth.User;
import com.smartcampus.auth.UserRepository;

import java.util.Optional;

public class JpaUserRepositoryAdapter implements UserRepository {

    private final SpringDataUserRepository repository;

    public JpaUserRepositoryAdapter(SpringDataUserRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return repository.findByEmail(email)
                .map(entity -> new User(
                        entity.getEmail(),
                        entity.getPasswordHash(),
                        entity.getRole(),
                        entity.isActive()
                ));
    }

    @Override
    public void save(User user) {
        UserEntity entity = new UserEntity(
                user.email(),
                user.passwordHash(),
                user.role(),
                user.active()
        );

        repository.save(entity);
    }
}