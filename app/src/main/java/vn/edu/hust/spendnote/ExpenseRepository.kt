package vn.edu.hust.spendnote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.LocalDate

data class Expense(
    val id: String,
    val date: LocalDate,
    val createdAt: Timestamp,
    val amountVnd: Long,
    val description: String,
    val categoryId: String,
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

class ExpenseRepository(private val db: FirebaseFirestore) {
    fun observe(uid: String): Flow<LedgerState.Snapshot> =
        db.collection("users").document(uid).collection("transactions")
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
