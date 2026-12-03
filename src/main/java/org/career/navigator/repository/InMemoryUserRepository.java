package org.career.navigator.repository;
import org.career.navigator.model.User;

import java.util.concurrent.ConcurrentHashMap;

public class InMemoryUserRepository implements UserRepository {

    private final ConcurrentHashMap<String, User> users = new ConcurrentHashMap<>();

    @Override
    public void save(User user) {
        users.put(user.email, user);
    }

    @Override
    public User findByEmail(String email) {
        return users.get(email);
    }
}

