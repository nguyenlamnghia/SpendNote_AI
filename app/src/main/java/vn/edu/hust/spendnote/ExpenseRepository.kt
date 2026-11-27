package vn.edu.hust.spendnote

import com.google.firebase.Timestamp
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

data class Expense(
    val id: String,
    val date: LocalDate,
    val createdAt: Timestamp,
    val amountVnd: Long,
    val description: String,
    val categoryId: String,
    val pending: Boolean
)

data class Budget(
    val month: YearMonth,
    val limitVnd: Long,
    val pending: Boolean
)

sealed interface LedgerState {
    data object Loading : LedgerState
    data object ReadError : LedgerState
    data class Snapshot(
        val expenses: List<Expense>,
        val fromCache: Boolean,
        val pending: Boolean
    ) : LedgerState {
        val confirmed: Boolean get() = !fromCache && !pending
    }
}

sealed interface BudgetState {
    data object Loading : BudgetState
    data object ReadError : BudgetState
    data class Snapshot(
        val budgets: Map<YearMonth, Budget>,
        val fromCache: Boolean,
        val pending: Boolean
    ) : BudgetState {
        val confirmed: Boolean get() = !fromCache && !pending
    }
}

class ExpenseRepository(private val db: FirebaseFirestore) {
    private fun transactions(uid: String) = db.collection("users").document(uid).collection("transactions")
    private fun budgets(uid: String) = db.collection("users").document(uid).collection("budgets")

    fun saveBudget(uid: String, month: YearMonth, limitVnd: Long): Task<Void> {
        require(limitVnd > 0)
        return budgets(uid).document(month.toString()).set(
            mapOf("limitVnd" to limitVnd, "updatedAt" to FieldValue.serverTimestamp())
        )
    }

    fun deleteBudget(uid: String, month: YearMonth): Task<Void> =
        budgets(uid).document(month.toString()).delete()

    fun observeBudgets(uid: String): Flow<BudgetState.Snapshot> =
        budgets(uid)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                val map = buildMap {
                    for (doc in snapshot.documents) {
                        val budget = readBudget(doc) ?: continue
                        put(budget.month, budget)
                    }
                }
                BudgetState.Snapshot(map, snapshot.metadata.isFromCache, snapshot.metadata.hasPendingWrites())
            }
            .flowOn(Dispatchers.Default)

    private fun readBudget(doc: DocumentSnapshot): Budget? {
        val month = runCatching { YearMonth.parse(doc.id) }.getOrNull() ?: return null
        val limit = (doc.get("limitVnd") as? Number)?.toLong()?.takeIf { it > 0 } ?: return null
        return Budget(month = month, limitVnd = limit, pending = doc.metadata.hasPendingWrites())
    }

    fun writeGroup(uid: String, group: VoiceReview): Task<Void> {
        require(group.valid)
        val batch = db.batch()
        group.cards.forEach { card ->
            require(card.original == null)
            batch.set(transactions(uid).document(card.id), card.fields() + mapOf(
                "inputSource" to "voice", "createdAt" to requireNotNull(card.createdAt),
                "updatedAt" to FieldValue.serverTimestamp()))
        }
        return batch.commit()
    }

    fun write(uid: String, draft: ExpenseDraft): Task<Void> {
        val doc = transactions(uid).document(draft.id)
        if (draft.confirmDelete) {
            require(draft.original != null)
            return doc.delete()
        }
        require(draft.validAmount && draft.validDate)
        val fields = draft.fields() + ("updatedAt" to FieldValue.serverTimestamp())
        return if (draft.original == null) {
            doc.set(fields + mapOf("createdAt" to requireNotNull(draft.createdAt), "inputSource" to "manual"))
        } else {
            doc.update(fields)
        }
    }

    fun observe(uid: String): Flow<LedgerState.Snapshot> =
        transactions(uid)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                val expenses = snapshot.documents.map(::readExpense).sortedWith(
                    compareByDescending<Expense> { it.date }
                        .thenByDescending { it.createdAt }
                        .thenBy { it.id }
                )
                LedgerState.Snapshot(expenses, snapshot.metadata.isFromCache, snapshot.metadata.hasPendingWrites())
            }
            .flowOn(Dispatchers.Default)

    private fun readExpense(doc: DocumentSnapshot) = Expense(
        id = doc.id,
        date = LocalDate.parse(requireNotNull(doc.getString("expenseDate"))),
        createdAt = requireNotNull(doc.getTimestamp("createdAt")),
        amountVnd = requireNotNull(doc.get("amountVnd") as? Long),
        description = requireNotNull(doc.getString("description")),
        categoryId = requireNotNull(doc.getString("categoryId")),
        pending = doc.metadata.hasPendingWrites()
    )
}
