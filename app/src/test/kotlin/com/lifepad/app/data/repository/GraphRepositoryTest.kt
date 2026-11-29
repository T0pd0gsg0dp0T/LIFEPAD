package com.lifepad.app.data.repository

import com.google.common.truth.Truth.assertThat
import com.lifepad.app.data.graph.GraphData
import com.lifepad.app.data.graph.GraphEdge
import com.lifepad.app.data.graph.GraphNode
import com.lifepad.app.data.graph.NodeType
import com.lifepad.app.data.local.entity.HashtagEntity
import com.lifepad.app.data.local.entity.JournalEntryEntity
import com.lifepad.app.data.local.entity.NoteEntity
import com.lifepad.app.data.local.entity.TransactionEntity
import com.lifepad.app.data.local.entity.TransactionType
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test

class GraphRepositoryTest {

    private val noteRepository = mockk<NoteRepository>()
    private val journalRepository = mockk<JournalRepository>()
    private val financeRepository = mockk<FinanceRepository>()
    private val hashtagRepository = mockk<HashtagRepository>()

    private val graphRepository = GraphRepository(
        noteRepository = noteRepository,
        journalRepository = journalRepository,
        financeRepository = financeRepository,
        hashtagRepository = hashtagRepository
    )

    @Test
    fun getGraphData_returnsEmptyGraph_whenNoData() = runBlocking {
        coEvery { noteRepository.getAllNotes() } returns flowOf(emptyList())
        coEvery { journalRepository.getAllEntries() } returns flowOf(emptyList())
        coEvery { financeRepository.getAllTransactions() } returns flowOf(emptyList())
        coEvery { hashtagRepository.getHashtagsForNote(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForEntry(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForTransaction(any()) } returns emptyList()
        coEvery { noteRepository.getOutgoingLinksForNote(any()) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        assertThat(result.nodes).isEmpty()
        assertThat(result.edges).isEmpty()
    }

    @Test
    fun getGraphData_createsNoteNodesWithWikilinks() = runBlocking {
        val note1 = NoteEntity(
            id = 1, title = "Note A", content = "Content",
            folderId = 1, createdAt = 0, updatedAt = 0, isPinned = false
        )
        val note2 = NoteEntity(
            id = 2, title = "Note B", content = "Content",
            folderId = 1, createdAt = 0, updatedAt = 0, isPinned = false
        )
        val hashtag = HashtagEntity(id = 1, name = "work", usageCount = 2, createdAt = 0)

        coEvery { noteRepository.getAllNotes() } returns flowOf(listOf(note1, note2))
        coEvery { journalRepository.getAllEntries() } returns flowOf(emptyList())
        coEvery { financeRepository.getAllTransactions() } returns flowOf(emptyList())
        coEvery { hashtagRepository.getHashtagsForNote(1) } returns listOf(hashtag)
        coEvery { hashtagRepository.getHashtagsForNote(2) } returns listOf(hashtag)
        coEvery { hashtagRepository.getHashtagsForEntry(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForTransaction(any()) } returns emptyList()
        coEvery { noteRepository.getOutgoingLinksForNote(1) } returns flowOf(listOf(note2))
        coEvery { noteRepository.getOutgoingLinksForNote(2) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        // 2 note nodes + 1 hashtag node
        assertThat(result.nodes).hasSize(3)
        val noteNodes = result.nodes.filter { it.type == NodeType.NOTE }
        assertThat(noteNodes).hasSize(2)
        val hashtagNodes = result.nodes.filter { it.type == NodeType.HASHTAG }
        assertThat(hashtagNodes).hasSize(1)
        assertThat(hashtagNodes.first().title).isEqualTo("#work")

        // 1 wikilink edge (note1 -> note2) + 2 hashtag edges
        assertThat(result.edges).hasSize(3)
        val wikilinkEdge = result.edges.find { it.sourceId == "note_1" && it.targetId == "note_2" }
        assertThat(wikilinkEdge).isNotNull()
    }

    @Test
    fun getGraphData_createsJournalEntryNodesWithHashtagsAndWikilinks() = runBlocking {
        val note = NoteEntity(
            id = 1, title = "Referenced Note", content = "Content",
            folderId = 1, createdAt = 0, updatedAt = 0, isPinned = false
        )
        val entry = JournalEntryEntity(
            id = 10, content = "Today I thought about [[Referenced Note]] #mood",
            mood = 5, template = "free", entryDate = 0,
            createdAt = 0, updatedAt = 0, isPinned = false
        )
        val hashtag = HashtagEntity(id = 1, name = "mood", usageCount = 1, createdAt = 0)

        coEvery { noteRepository.getAllNotes() } returns flowOf(listOf(note))
        coEvery { journalRepository.getAllEntries() } returns flowOf(listOf(entry))
        coEvery { financeRepository.getAllTransactions() } returns flowOf(emptyList())
        coEvery { hashtagRepository.getHashtagsForNote(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForEntry(10) } returns listOf(hashtag)
        coEvery { hashtagRepository.getHashtagsForTransaction(any()) } returns emptyList()
        coEvery { noteRepository.getOutgoingLinksForNote(any()) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        val entryNodes = result.nodes.filter { it.type == NodeType.JOURNAL_ENTRY }
        assertThat(entryNodes).hasSize(1)
        val entryNode = entryNodes.first()
        assertThat(entryNode.id).isEqualTo("entry_10")

        // Entry -> hashtag edge
        val hashtagEdge = result.edges.find { it.sourceId == "entry_10" && it.targetId == "hashtag_mood" }
        assertThat(hashtagEdge).isNotNull()

        // Entry -> note wikilink edge
        val wikilinkEdge = result.edges.find { it.sourceId == "entry_10" && it.targetId == "note_1" }
        assertThat(wikilinkEdge).isNotNull()
    }

    @Test
    fun getGraphData_createsTransactionNodesWithHashtags() = runBlocking {
        val now = System.currentTimeMillis()
        val transaction = TransactionEntity(
            id = 100, amount = 25.50, type = TransactionType.EXPENSE,
            categoryId = 1, description = "Coffee #work",
            accountId = 1, transactionDate = now,
            createdAt = now, updatedAt = now
        )
        val hashtag = HashtagEntity(id = 1, name = "work", usageCount = 1, createdAt = 0)

        coEvery { noteRepository.getAllNotes() } returns flowOf(emptyList())
        coEvery { journalRepository.getAllEntries() } returns flowOf(emptyList())
        coEvery { financeRepository.getAllTransactions() } returns flowOf(listOf(transaction))
        coEvery { hashtagRepository.getHashtagsForNote(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForEntry(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForTransaction(100) } returns listOf(hashtag)
        coEvery { noteRepository.getOutgoingLinksForNote(any()) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        val txnNodes = result.nodes.filter { it.type == NodeType.TRANSACTION }
        assertThat(txnNodes).hasSize(1)
        assertThat(txnNodes.first().id).isEqualTo("transaction_100")
        assertThat(txnNodes.first().title).isEqualTo("Coffee #work")

        val hashtagEdge = result.edges.find { it.sourceId == "transaction_100" && it.targetId == "hashtag_work" }
        assertThat(hashtagEdge).isNotNull()
    }

    @Test
    fun getGraphData_deduplicatesHashtagNodes() = runBlocking {
        val note1 = NoteEntity(id = 1, title = "A", content = "", folderId = 1, createdAt = 0, updatedAt = 0, isPinned = false)
        val note2 = NoteEntity(id = 2, title = "B", content = "", folderId = 1, createdAt = 0, updatedAt = 0, isPinned = false)
        val hashtag = HashtagEntity(id = 1, name = "common", usageCount = 2, createdAt = 0)

        coEvery { noteRepository.getAllNotes() } returns flowOf(listOf(note1, note2))
        coEvery { journalRepository.getAllEntries() } returns flowOf(emptyList())
        coEvery { financeRepository.getAllTransactions() } returns flowOf(emptyList())
        coEvery { hashtagRepository.getHashtagsForNote(1) } returns listOf(hashtag)
        coEvery { hashtagRepository.getHashtagsForNote(2) } returns listOf(hashtag)
        coEvery { hashtagRepository.getHashtagsForEntry(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForTransaction(any()) } returns emptyList()
        coEvery { noteRepository.getOutgoingLinksForNote(any()) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        val hashtagNodes = result.nodes.filter { it.type == NodeType.HASHTAG }
        assertThat(hashtagNodes).hasSize(1)
        assertThat(hashtagNodes.first().id).isEqualTo("hashtag_common")
    }

    @Test
    fun getGraphData_ignoresWikilinksToNonExistentNotes() = runBlocking {
        val entry = JournalEntryEntity(
            id = 1, content = "See [[NonExistent Note]]",
            mood = 5, template = "free", entryDate = 0,
            createdAt = 0, updatedAt = 0, isPinned = false
        )

        coEvery { noteRepository.getAllNotes() } returns flowOf(emptyList())
        coEvery { journalRepository.getAllEntries() } returns flowOf(listOf(entry))
        coEvery { financeRepository.getAllTransactions() } returns flowOf(emptyList())
        coEvery { hashtagRepository.getHashtagsForNote(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForEntry(any()) } returns emptyList()
        coEvery { hashtagRepository.getHashtagsForTransaction(any()) } returns emptyList()
        coEvery { noteRepository.getOutgoingLinksForNote(any()) } returns flowOf(emptyList())

        val result = graphRepository.getGraphData()

        // No edges to non-existent notes
        val wikilinkEdges = result.edges.filter { it.sourceId.startsWith("entry_") && it.targetId.startsWith("note_") }
        assertThat(wikilinkEdges).isEmpty()
    }
}