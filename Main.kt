import java.time.LocalDate
import java.util.UUID

// --- 値オブジェクト ---
data class TaskId(val value: UUID) {
    companion object {
        // 新規作成時に重複しない一意のIDを自動生成する
        fun generate(): TaskId = TaskId(UUID.randomUUID())
    }
}

data class TaskTitle(val value: String) {
    init {
        require(value.isNotBlank()) { "タイトルは空白にできません" }
        require(!value.contains("\n") && !value.contains("\r")) { "タイトルに改行は含められません" }
        require(value.length <= 30) { "タイトルは30文字以内にしてください" }
    }
}

data class TaskMemo(val value: String) {
    init {
        require(value.length <= 100) { "メモは100文字以内にしてください" }
    }
}

data class DueDate(val value: LocalDate)

// --- エンティティ ---
// DB等からの復元ができるよう data class（公開コンストラクタ）を採用
data class Task(
    val id: TaskId,
    val title: TaskTitle,
    val memo: TaskMemo,
    val dueDate: DueDate,
    val isCompleted: Boolean = false
) {
    companion object {
        // 新規タスク作成用のファクトリメソッド（ID自動発行・未完了で作成）
        fun create(
            title: TaskTitle,
            memo: TaskMemo,
            dueDate: DueDate
        ): Task {
            return Task(
                id = TaskId.generate(),
                title = title,
                memo = memo,
                dueDate = dueDate,
                isCompleted = false
            )
        }
    }

    // 1. タスクを完了状態にした新しい Task を返す
    fun complete(): Task = copy(isCompleted = true)

    // 2. タスクを未完了状態に戻した新しい Task を返す
    fun reopen(): Task = copy(isCompleted = false)

    // 3. タイトルとメモを編集した新しい Task を返す
    fun edit(newTitle: TaskTitle, newMemo: TaskMemo): Task =
        copy(title = newTitle, memo = newMemo)

    // 4. 期限を変更した新しい Task を返す
    fun changeDueDate(newDueDate: DueDate): Task =
        copy(dueDate = newDueDate)

    // エンティティの同一性：状態が変わっても id が同じなら「同じタスク」と判定する
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Task) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

// --- リポジトリ ---
interface TaskRepository {
    fun save(task: Task)
    fun findAll(): List<Task>
    fun findById(id: TaskId): Task?
    fun delete(id: TaskId)
}

class InMemoryTaskRepository : TaskRepository {
    private val storage = mutableMapOf<TaskId, Task>()

    override fun save(task: Task) {
        storage[task.id] = task
    }

    override fun findAll(): List<Task> = storage.values.toList()

    override fun findById(id: TaskId): Task? = storage[id]

    override fun delete(id: TaskId) {
        storage.remove(id)
    }
}

// --- 一覧を見やすく表示するためのヘルパー関数 ---
fun printTasks(title: String, tasks: List<Task>) {
    println("=== $title ===")
    if (tasks.isEmpty()) {
        println("（タスクはありません）")
    } else {
        tasks.forEach { task ->
            val status = if (task.isCompleted) "[完了✅]" else "[未完了]"
            println("$status ${task.title.value} (期限: ${task.dueDate.value}) メモ: ${task.memo.value}")
        }
    }
    println()
}

// --- 6つの機能すべてを動かす main 関数 ---
fun main() {
    val repository: TaskRepository = InMemoryTaskRepository()

    // ① タスクの追加（新規作成時は create を使う）
    val task1 = Task.create(
        title = TaskTitle("牛乳を買う"),
        memo = TaskMemo("帰りにスーパーに寄る"),
        dueDate = DueDate(LocalDate.of(2026, 11, 30))
    )
    val task2 = Task.create(
        title = TaskTitle("レポート作成"),
        memo = TaskMemo(""),
        dueDate = DueDate(LocalDate.of(2026, 12, 1))
    )
    repository.save(task1)
    repository.save(task2)

    // ② タスク一覧の表示
    printTasks("1. タスクを2件追加しました", repository.findAll())

    // ③ タスクの完了（task1 を完了にする）
    val completedTask1 = task1.complete()
    repository.save(completedTask1)
    println("※ 状態が変わってもIDが同じなら同一タスクと判定されるか？ -> ${task1 == completedTask1}\n")
    printTasks("2. 「牛乳を買う」を完了にしました", repository.findAll())

    // ④ タスク内容の編集 ＆ ⑤ 期限の設定（task2 を編集・期限延長）
    val editedTask2 = task2
        .edit(TaskTitle("DDD設計レポート作成"), TaskMemo("図解も追加する"))
        .changeDueDate(DueDate(LocalDate.of(2026, 12, 5)))
    repository.save(editedTask2)
    printTasks("3. 「レポート作成」のタイトル・メモ・期限を変更しました", repository.findAll())

    // ⑥ タスクの削除（task1 を削除）
    repository.delete(task1.id)
    printTasks("4. 「牛乳を買う」を削除しました", repository.findAll())
}
