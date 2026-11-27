package vn.edu.hust.spendnote

import java.time.LocalDate

fun voiceDrafts(text: String, reference: LocalDate, classifier: CategoryClassifier) =
    ExpenseParser.parse(text, reference).map { row ->
        ExpenseDraft(amount = row.amount?.toString().orEmpty(), date = row.date?.toString().orEmpty(),
            description = row.description, category = classifier.predict(row.description))
    }
