package ru.shpakova.marketplace.services
import ru.shpakova.marketplace.domain.user.User
import ru.shpakova.marketplace.repositories.UserRepository
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserServiceTest {
    @Test
    fun existingSubjectKeepsItsLocalProfileWithoutAnotherInsert() {
        val repository = FakeUserRepository()
        val existing = User(UUID.randomUUID(), "existing-subject")
        repository.users[existing.keycloakSubject] = existing

        assertEquals(existing, UserService(repository).getOrCreateByKeycloakSubject(existing.keycloakSubject))
        assertEquals(0, repository.insertAttempts)
    }

    @Test
    fun firstRequestCreatesProfileAndSubsequentRequestsReuseIt() {
        val repository = FakeUserRepository()
        val service = UserService(repository)

        val first = service.getOrCreateByKeycloakSubject("new-subject")
        val second = service.getOrCreateByKeycloakSubject("new-subject")
        val other = service.getOrCreateByKeycloakSubject("other-subject")

        assertEquals("new-subject", first.keycloakSubject)
        assertEquals(first, second)
        assertTrue(first.id != other.id)
        assertEquals(2, repository.insertAttempts)
    }

    @Test
    fun concurrentInsertWinnerIsReturnedInsteadOfUnusedCandidateId() {
        val winner = User(UUID.randomUUID(), "shared-subject")
        val repository =
            object : UserRepository {
                private var inserted = false

                override fun getByKeycloakSubject(keycloakSubject: String) = if (inserted) winner else null

                override fun createIfAbsent(
                    id: UUID,
                    keycloakSubject: String,
                ): Int {
                    inserted = true
                    return 0 // Another request inserted this subject before our insert.
                }
            }

        assertEquals(winner, UserService(repository).getOrCreateByKeycloakSubject(winner.keycloakSubject))
    }

    private class FakeUserRepository : UserRepository {
        val users = mutableMapOf<String, User>()
        var insertAttempts = 0

        override fun getByKeycloakSubject(keycloakSubject: String) = users[keycloakSubject]

        override fun createIfAbsent(
            id: UUID,
            keycloakSubject: String,
        ): Int {
            insertAttempts++
            if (users.containsKey(keycloakSubject)) return 0
            users[keycloakSubject] = User(id, keycloakSubject)
            return 1
        }
    }
}
