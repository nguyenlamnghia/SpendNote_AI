package vn.edu.hust.spendnote

import android.view.LayoutInflater
import androidx.core.view.isVisible
import vn.edu.hust.spendnote.databinding.ReviewCardBinding
import vn.edu.hust.spendnote.databinding.VoiceReviewBinding

data class VoiceReview(val transcript: String, val cards: List<ExpenseDraft>) {
    val valid get() = cards.isNotEmpty() && cards.all { it.validAmount && it.validDate }
}

class ReviewScreen(val ui: VoiceReviewBinding, private val session: SessionViewModel) {
    private var rendered: VoiceReview? = null
    private var locked = false

    init {
        ui.root.isSaveFromParentEnabled = false
        ui.saveGroup.setOnClickListener { session.saveGroup() }
        ui.cancelGroup.setOnClickListener { session.cancelReview() }
    }

    fun show(review: VoiceReview, submitting: Boolean) {
        if (rendered == review && locked == submitting) return
        rendered = review
        locked = submitting
        val ctx = ui.root.context
        ui.reviewTranscript.text = review.transcript
        ui.cards.removeAllViews()
        review.cards.forEachIndexed { i, draft ->
            val row = ReviewCardBinding.inflate(LayoutInflater.from(ctx), ui.cards, false)
            row.cardTitle.text = ctx.getString(R.string.review_number, i + 1, draft.description)
            row.cardAmount.text = draft.amount.toLongOrNull()?.let { ctx.vnd(it) } ?: ctx.getString(R.string.review_missing_money)
            row.cardDetail.text = ctx.getString(draft.category.label) + " · " +
                draft.date.ifEmpty { ctx.getString(R.string.review_missing_date) }
            row.editCard.isEnabled = !submitting
            row.removeCard.isEnabled = !submitting
            val cardLabel = draft.description.ifBlank { ctx.getString(draft.category.label) }
            row.editCard.contentDescription = ctx.getString(R.string.a11y_edit_card, i + 1, cardLabel)
            row.removeCard.contentDescription = ctx.getString(R.string.a11y_remove_card, i + 1, cardLabel)
            row.editCard.setOnClickListener { session.editCard(draft.id) }
            row.removeCard.setOnClickListener { session.removeCard(draft.id) }
            ui.cards.addView(row.root)
        }
        ui.emptyReview.isVisible = review.cards.isEmpty()
        ui.saveGroup.isEnabled = review.valid && !submitting
        ui.cancelGroup.isEnabled = !submitting
    }
}
