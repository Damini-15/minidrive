package com.example.minidrive.repository;

import com.example.minidrive.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByUserName(String userName);

    @Query("""
            select u from User u
            where u.id <> :selfId
              and (lower(u.email) like lower(concat('%', :q, '%'))
                or lower(u.userName) like lower(concat('%', :q, '%')))
            order by u.userName, u.email
            """)
    List<User> search(@Param("selfId") Long selfId, @Param("q") String q, Pageable pageable);
}
