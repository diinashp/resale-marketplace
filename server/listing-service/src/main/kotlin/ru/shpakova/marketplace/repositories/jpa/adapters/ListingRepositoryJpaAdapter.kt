package ru.shpakova.marketplace.repositories.jpa.adapters

import jakarta.persistence.criteria.Predicate
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.jpa.domain.Specification
import org.springframework.stereotype.Repository
import ru.shpakova.marketplace.domain.listing.Listing
import ru.shpakova.marketplace.domain.listing.ListingFilter
import ru.shpakova.marketplace.domain.listing.enums.ListingStatus
import ru.shpakova.marketplace.persistence.jpa.entities.ListingJpaEntity
import ru.shpakova.marketplace.persistence.jpa.mappers.toDomain
import ru.shpakova.marketplace.persistence.jpa.mappers.toJpaEntity
import ru.shpakova.marketplace.repositories.ListingRepository
import ru.shpakova.marketplace.repositories.jpa.ListingJpaRepository
import java.math.BigDecimal
import java.util.UUID

@Repository
class ListingRepositoryJpaAdapter(
    private val listingJpaRepository: ListingJpaRepository,
) : ListingRepository {
    override fun save(listing: Listing) {
        val listingJpaEntity = listing.toJpaEntity()
        listingJpaRepository.save(listingJpaEntity)
    }

    override fun getById(id: UUID): Listing? {
        val listingJpaEntity = listingJpaRepository.findById(id).orElse(null)
        return listingJpaEntity?.let { listingJpaEntity.toDomain() }
    }

    override fun filterAvailableListings(
        listingFilter: ListingFilter,
        pageSize: Int,
        pageNumber: Int,
    ): List<Listing> {
        val specification =
            Specification<ListingJpaEntity> { root, _, builder ->
                val predicates = mutableListOf<Predicate>()

                predicates.add(
                    builder.equal(root.get<ListingStatus>("status"), ListingStatus.AVAILABLE),
                )

                val sellerId = listingFilter.sellerId
                if (sellerId != null) {
                    predicates.add(
                        builder.equal(root.get<UUID>("sellerId"), sellerId),
                    )
                }

                val minPrice = listingFilter.minPrice
                if (minPrice != null) {
                    predicates.add(
                        builder.greaterThanOrEqualTo(root.get<BigDecimal>("price"), minPrice),
                    )
                }

                val maxPrice = listingFilter.maxPrice
                if (maxPrice != null) {
                    predicates.add(
                        builder.lessThanOrEqualTo(root.get<BigDecimal>("price"), maxPrice),
                    )
                }

                builder.and(*predicates.toTypedArray())
            }

        val pageable = PageRequest.of(pageNumber, pageSize, Sort.by("price", "id"))

        val result = listingJpaRepository.findAll(specification, pageable)

        return result.content.map { it.toDomain() }
    }

    override fun getAllBySellerIdAndStatus(
        sellerId: UUID,
        status: ListingStatus,
    ): List<Listing> =
        listingJpaRepository.getAllBySellerIdAndStatus(sellerId, status).map {
            it.toDomain()
        }

    override fun getByIdForUpdate(id: UUID): Listing? {
        val listingJpaEntity = listingJpaRepository.findByIdForUpdate(id) ?: return null
        return listingJpaEntity.toDomain()
    }
}
