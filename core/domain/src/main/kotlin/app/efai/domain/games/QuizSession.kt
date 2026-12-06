package app.efai.domain.games

import app.efai.protocol.QuizObject

/**
 * Plays a schema-validated [QuizObject] ("mini quest" generated from a conversation, or the
 * built-in starter quest). Pure state; works fully offline once the quiz exists.
 */
class QuizSession(val quiz: QuizObject) {
    var index = 0; private set
    var correct = 0; private set
    /** Selected option for the current question, or null if unanswered. */
    var selected: Int? = null; private set

    val current get() = quiz.questions[index]
    val finished get() = index >= quiz.questions.size - 1 && selected != null
    val total get() = quiz.questions.size

    /** Returns true if the answer is correct. Answering twice is ignored. */
    fun answer(option: Int): Boolean {
        if (selected != null) return option == current.answerIndex
        require(option in current.options.indices)
        selected = option
        val ok = option == current.answerIndex
        if (ok) correct++
        return ok
    }

    /** Moves to the next question. Returns false when the quiz is over. */
    fun next(): Boolean {
        if (selected == null) return true
        if (index >= quiz.questions.size - 1) return false
        index++
        selected = null
        return true
    }
}
