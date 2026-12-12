import java.time.LocalDate
import java.util.UUID

// =====================================================================
// 1. ドメイン層（Entities 層：純粋なビジネスルール・値オブジェクト・エンティティ）
// =====================================================================

// 値オブジェクト（S：単一責任 - それぞれの項目のバリデーションだけを担当）
data class TaskId(val value: UUID) {
    companion object {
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

// エンティティ（DB復元に対応するため data class を維持）
data class Task(
    val id: TaskId,
    val title: TaskTitle,
    val memo: TaskMemo,
    val dueDate: DueDate,
    val isCompleted: Boolean = false
) {
    companion object {
        fun create(title: TaskTitle, memo: TaskMemo, dueDate: DueDate): Task {
            return Task(
                id = TaskId.generate(),
                title = title,
                memo = memo,
                dueDate = dueDate,
                isCompleted = false
            )
        }
    }

    fun complete(): Task = copy(isCompleted = true)
    fun reopen(): Task = copy(isCompleted = false)
    fun edit(newTitle: TaskTitle, newMemo: TaskMemo): Task = copy(title = newTitle, memo = newMemo)
    fun changeDueDate(newDueDate: DueDate): Task = copy(dueDate = newDueDate)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Task) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

// ファーストクラスコレクション（S：単一責任 - タスク一覧の集計・絞り込み・上限管理だけを担当）
data class Tasks(
    private val items: List<Task>
) {
    init {
        require(items.size <= 100) { "登録できるタスクは最大100件までです" }
    }

    fun incompleteOnly(): Tasks = Tasks(items.filter { !it.isCompleted })
    fun completedCount(): Int = items.count { it.isCompleted }
    fun totalCount(): Int = items.size
    fun isEmpty(): Boolean = items.isEmpty()

    fun asList(): List<Task> = items
}

// =====================================================================
// 2. アプリケーション層（Use Cases 層：操作ごとの手順と抽象インターフェース）
// =====================================================================

// I：インターフェース分離の原則
// 巨大な TaskRepository を「読み取り専用」と「書き込み専用」に分割
interface TaskReader {
    fun findAll(): Tasks
    fun findById(id: TaskId): Task?
}

interface TaskWriter {
    fun save(task: Task)
    fun delete(id: TaskId)
}

// 読み取り専用ヘルパー（存在確認の重複を防止）
private fun TaskReader.getOrThrow(id: TaskId): Task {
    return findById(id) ?: throw IllegalArgumentException("指定されたタスクが見つかりません: ${id.value}")
}

// D：依存性逆転の原則　表示処理も抽象インターフェースとして定義
interface TaskPresenter {
    fun render(header: String, tasks: Tasks)
}

// S：単一責任の原則　1ユースケース＝1つの操作（変更理由を1つに絞る）

//  タスク追加（件数確認のために Reader と Writer の両方を使用）
class AddTaskUseCase(
    private val reader: TaskReader,
    private val writer: TaskWriter
) {
    fun execute(title: String, memo: String, dueDate: LocalDate): Task {
        require(reader.findAll().totalCount() < 100) { "これ以上タスクを追加できません" }

        val newTask = Task.create(
            title = TaskTitle(title),
            memo = TaskMemo(memo),
            dueDate = DueDate(dueDate)
        )
        writer.save(newTask)
        return newTask
    }
}

// タスク完了
class CompleteTaskUseCase(
    private val reader: TaskReader,
    private val writer: TaskWriter
) {
    fun execute(taskId: TaskId) {
        val task = reader.getOrThrow(taskId)
        writer.save(task.complete())
    }
}

// タスク内容（タイトル・メモ）の編集（期限変更と責任を分離）
class EditTaskContentUseCase(
    private val reader: TaskReader,
    private val writer: TaskWriter
) {
    fun execute(taskId: TaskId, newTitle: String, newMemo: String) {
        val task = reader.getOrThrow(taskId)
        writer.save(task.edit(TaskTitle(newTitle), TaskMemo(newMemo)))
    }
}

// タスク期限の変更（内容編集と責任を分離）
class ChangeTaskDueDateUseCase(
    private val reader: TaskReader,
    private val writer: TaskWriter
) {
    fun execute(taskId: TaskId, newDueDate: LocalDate) {
        val task = reader.getOrThrow(taskId)
        writer.save(task.changeDueDate(DueDate(newDueDate)))
    }
}

// タスク削除（Writer だけに依存し、不要な読み取り機能を知らない）
class DeleteTaskUseCase(
    private val writer: TaskWriter
) {
    fun execute(taskId: TaskId) {
        writer.delete(taskId)
    }
}

//  タスク一覧取得（Reader だけに依存し、不要な書き込み・削除機能を知らない）
class GetTasksUseCase(
    private val reader: TaskReader
) {
    fun execute(): Tasks = reader.findAll()
}

// =====================================================================
// 3. インフラ層・プレゼンテーション層（Interface Adapters 層）
// =====================================================================

// L：リスコフの置換原則 ＆ O：開放・閉鎖の原則
// TaskReader と TaskWriter の両方の契約を正しく実装する
class InMemoryTaskRepository : TaskReader, TaskWriter {
    private val storage = mutableMapOf<TaskId, Task>()

    override fun save(task: Task) {
        storage[task.id] = task
    }

    override fun findAll(): Tasks = Tasks(storage.values.toList())

    override fun findById(id: TaskId): Task? = storage[id]

    override fun delete(id: TaskId) {
        storage.remove(id)
    }
}

// TaskPresenter のコンソール向け実装（将来 htmx 用に変えるときは新クラスを足すだけで済む）
class ConsoleTaskPresenter : TaskPresenter {
    override fun render(header: String, tasks: Tasks) {
        println("=== $header（全${tasks.totalCount()}件 / 完了${tasks.completedCount()}件） ===")
        if (tasks.isEmpty()) {
            println("（タスクはありません）")
        } else {
            tasks.asList().forEach { task ->
                val status = if (task.isCompleted) "[完了✅]" else "[未完了]"
                println("$status ${task.title.value} (期限: ${task.dueDate.value}) メモ: ${task.memo.value}")
            }
        }
        println()
    }
}

// =====================================================================
// 4. 最外層（Frameworks & Drivers 層：部品の組み立てと実行）
// =====================================================================
fun main() {
    // 実装インスタンスの生成（TaskReader / TaskWriter / TaskPresenter として扱う）
    val repository = InMemoryTaskRepository()
    val reader: TaskReader = repository
    val writer: TaskWriter = repository
    val presenter: TaskPresenter = ConsoleTaskPresenter()

    // 各ユースケースに必要な権限（Reader / Writer）だけを注入
    val addTask = AddTaskUseCase(reader, writer)
    val completeTask = CompleteTaskUseCase(reader, writer)
    val editContent = EditTaskContentUseCase(reader, writer)
    val changeDueDate = ChangeTaskDueDateUseCase(reader, writer)
    val deleteTask = DeleteTaskUseCase(writer)
    val getTasks = GetTasksUseCase(reader)

    //  タスクの追加
    val task1 = addTask.execute("牛乳を買う", "帰りにスーパーに寄る", LocalDate.of(2026, 11, 30))
    val task2 = addTask.execute("レポート作成", "", LocalDate.of(2026, 12, 1))
    presenter.render("1. タスクを2件追加しました", getTasks.execute())

    // タスクの完了
    completeTask.execute(task1.id)
    presenter.render("2. 「牛乳を買う」を完了にしました", getTasks.execute())

    // 未完了タスクのみ抽出
    presenter.render("※ 未完了タスクのみ抽出", getTasks.execute().incompleteOnly())

    //  タスク内容の編集 ＆ 期限の変更（それぞれの専用ユースケースで実行）
    editContent.execute(task2.id, "DDD設計レポート作成", "図解も追加する")
    changeDueDate.execute(task2.id, LocalDate.of(2026, 12, 5))
    presenter.render("3. 「レポート作成」の内容と期限を更新しました", getTasks.execute())

    // タスクの削除
    deleteTask.execute(task1.id)
    presenter.render("4. 「牛乳を買う」を削除しました", getTasks.execute())
}