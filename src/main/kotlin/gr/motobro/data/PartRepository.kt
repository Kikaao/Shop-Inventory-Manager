package gr.motobro.data

import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.ResultRow
import java.time.LocalDateTime

class PartRepository {

    /** All non-deleted parts with their fitments. Search/filtering happens in memory (Greek-aware). */
    suspend fun listActive(): List<PartWithFitments> = Db.tx {
        val missingVat = missingVatByPrice()
        val parts = Parts.selectAll()
            .where { Parts.isDeleted eq false }
            .map { it.toPart() }
            .map { it.copy(costVatRate = missingVat[it.id to it.costPriceCents] ?: 0) }
            .sortedByName { it.name }

        val ids = parts.map { it.id }
        val fitmentsByPart: Map<Long, List<BikeModel>> = if (ids.isEmpty()) emptyMap() else {
            (PartFitments innerJoin BikeModels)
                .selectAll()
                .where { PartFitments.partId inList ids }
                .groupBy(
                    keySelector = { it[PartFitments.partId].value },
                    valueTransform = {
                        BikeModel(
                            id = it[BikeModels.id].value,
                            brand = it[BikeModels.brand],
                            model = it[BikeModels.model],
                        )
                    },
                )
        }
        parts.map { PartWithFitments(it, fitmentsByPart[it.id].orEmpty().sortedBy(BikeModel::display)) }
    }

    suspend fun create(input: PartInput): Long = Db.tx {
        ensureSkuFree(input.sku, excludeId = null)
        val now = LocalDateTime.now()
        val id = Parts.insertAndGetId {
            it[sku] = input.sku
            it[name] = input.name
            it[category] = input.category
            it[description] = input.description
            it[quantity] = input.quantity
            it[costPriceCents] = input.costPriceCents
            it[retailPriceCents] = input.retailPriceCents
            it[wholesalePriceCents] = input.wholesalePriceCents
            it[shelfLocation] = input.shelfLocation
            it[vatRate] = input.vatRate
            it[supplierId] = input.supplierId
            it[lowStockThreshold] = input.lowStockThreshold
            it[createdAt] = now
            it[updatedAt] = now
        }.value
        replaceFitments(id, input.fitments)
        id
    }

    suspend fun update(id: Long, input: PartInput): Unit = Db.tx {
        // An old part that shares its code can still be edited, as long as the code stays the same.
        val oldSku = Parts.selectAll().where { Parts.id eq id }.first()[Parts.sku]
        if (foldLetters(oldSku) != foldLetters(input.sku)) ensureSkuFree(input.sku, excludeId = id)
        Parts.update({ Parts.id eq id }) {
            it[sku] = input.sku
            it[name] = input.name
            it[category] = input.category
            it[description] = input.description
            it[quantity] = input.quantity
            it[costPriceCents] = input.costPriceCents
            it[retailPriceCents] = input.retailPriceCents
            it[wholesalePriceCents] = input.wholesalePriceCents
            it[shelfLocation] = input.shelfLocation
            it[vatRate] = input.vatRate
            it[supplierId] = input.supplierId
            it[lowStockThreshold] = input.lowStockThreshold
            it[updatedAt] = LocalDateTime.now()
        }
        replaceFitments(id, input.fitments)
    }

    suspend fun softDelete(id: Long): Unit = Db.tx {
        Parts.update({ Parts.id eq id }) {
            it[isDeleted] = true
            it[updatedAt] = LocalDateTime.now()
        }
    }

    // ---- internals (must run inside a transaction) ----

    private fun ensureSkuFree(sku: String, excludeId: Long?) {
        // "abc-123", "ABC 123" and the same keys typed in Greek are one part code.
        val clash = findActivePart(sku, excludeId) ?: return
        val part = Parts.selectAll().where { Parts.id eq clash }.first()
        throw DuplicateSkuException(sku, "${part[Parts.sku]} — ${part[Parts.name]}")
    }

    private fun replaceFitments(partId: Long, fitments: List<Pair<String, String>>) {
        PartFitments.deleteWhere { PartFitments.partId eq partId }
        fitments
            .map { (brand, model) -> brand.trim() to model.trim() }
            .filter { it.first.isNotEmpty() || it.second.isNotEmpty() }
            // Case-insensitive: distinct-by-case would let "Honda"/"honda" both resolve to the
            // same bike model row below and collide on the (part_id, bike_model_id) primary key.
            .distinctBy { (brand, model) -> brand.uppercase() to model.uppercase() }
            .forEach { (brand, model) ->
                val modelId = getOrCreateBikeModel(brand, model)
                PartFitments.insert {
                    it[PartFitments.partId] = partId
                    it[bikeModelId] = modelId
                }
            }
    }

    private fun getOrCreateBikeModel(brand: String, model: String): Long {
        // Case-insensitive: "Honda"/"honda" must reuse the same model tag, not fork it.
        val existing = BikeModels.selectAll()
            .firstOrNull { it[BikeModels.brand].uppercase() == brand.uppercase() && it[BikeModels.model].uppercase() == model.uppercase() }
        if (existing != null) return existing[BikeModels.id].value
        return BikeModels.insertAndGetId {
            it[BikeModels.brand] = brand
            it[BikeModels.model] = model
        }.value
    }

    private fun ResultRow.toPart() = Part(
        id = this[Parts.id].value,
        sku = this[Parts.sku],
        name = this[Parts.name],
        category = this[Parts.category],
        description = this[Parts.description],
        quantity = this[Parts.quantity],
        costPriceCents = this[Parts.costPriceCents],
        retailPriceCents = this[Parts.retailPriceCents],
        wholesalePriceCents = this[Parts.wholesalePriceCents],
        shelfLocation = this[Parts.shelfLocation],
        lowStockThreshold = this[Parts.lowStockThreshold],
        vatRate = this[Parts.vatRate],
        supplierId = this[Parts.supplierId]?.value,
    )
}

/** Compared here and not in SQL, because SQLite can't change the case of Greek leters. Needs a transaction. */
internal fun findActivePart(sku: String, excludeId: Long? = null): Long? {
    val parts = Parts.selectAll().where { Parts.isDeleted eq false }.filter { it[Parts.id].value != excludeId }
    // The exact one first, older data can have both "TAK22" and "TAK-22".
    val found = parts.firstOrNull { foldLetters(it[Parts.sku]) == foldLetters(sku) } ?: parts.firstOrNull { sameCode(it[Parts.sku], sku) }
    return found?.get(Parts.id)?.value
}
