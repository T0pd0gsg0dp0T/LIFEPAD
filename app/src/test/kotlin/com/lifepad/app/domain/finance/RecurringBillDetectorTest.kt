package com.lifepad.app.domain.finance

import com.google.common.truth.Truth.assertThat
import com.lifepad.app.data.local.entity.BillFrequency
import com.lifepad.app.data.local.entity.TransactionEntity
import com.lifepad.app.data.local.entity.TransactionType
import org.junit.Test
import java.util.concurrent.TimeUnit

class RecurringBillDetectorTest {

    private fun txn(
        description: String,
        amount: Double,
        daysAgo: Int,
        categoryId: Long = 1,
        type: TransactionType = TransactionType.EXPENSE
    ): TransactionEntity {
        val now = System.currentTimeMillis()
        return TransactionEntity(
            id = 0,
            amount = amount,
            type = type,
            categoryId = categoryId,
            description = description,
            accountId = 1,
            transactionDate = now - TimeUnit.DAYS.toMillis(daysAgo.toLong()),
            createdAt = now,
            updatedAt = now
        )
    }

    @Test
    fun detect_returnsEmpty_whenLessThanTwoTransactions() {
        val transactions = listOf(txn("Netflix", 15.99, 30))
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).isEmpty()
    }

    @Test
    fun detect_findsMonthlySubscription_withConsistentAmount() {
        val transactions = listOf(
            txn("Netflix", 15.99, 60),
            txn("Netflix", 15.99, 30),
            txn("Netflix", 15.99, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(1)
        val bill = result[0]
        assertThat(bill.name).isEqualTo("netflix")
        assertThat(bill.amount).isEqualTo(15.99)
        assertThat(bill.frequency).isEqualTo(BillFrequency.MONTHLY)
        assertThat(bill.detectedFromCount).isEqualTo(3)
    }

    @Test
    fun detect_rejectsInconsistentAmounts_highCV() {
        val transactions = listOf(
            txn("Electric", 85.00, 60),
            txn("Electric", 120.00, 30), // 41% increase
            txn("Electric", 88.00, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).isEmpty()
    }

    @Test
    fun detect_handlesWeeklyFrequency() {
        val transactions = listOf(
            txn("Coffee Shop", 4.50, 21),
            txn("Coffee Shop", 4.50, 14),
            txn("Coffee Shop", 4.50, 7),
            txn("Coffee Shop", 4.50, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(1)
        assertThat(result[0].frequency).isEqualTo(BillFrequency.WEEKLY)
    }

    @Test
    fun detect_handlesBiweeklyFrequency() {
        val transactions = listOf(
            txn("Payroll Deduction", 200.00, 42),
            txn("Payroll Deduction", 200.00, 28),
            txn("Payroll Deduction", 200.00, 14),
            txn("Payroll Deduction", 200.00, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(1)
        assertThat(result[0].frequency).isEqualTo(BillFrequency.BIWEEKLY)
    }

    @Test
    fun detect_normalizesDescription_stripsHashtagsAndPunctuation() {
        val transactions = listOf(
            txn("Netflix #entertainment", 15.99, 30),
            txn("netflix!", 15.99, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(1)
        assertThat(result[0].name).isEqualTo("netflix")
    }

    @Test
    fun detect_ignoresIncomeTransactions() {
        val transactions = listOf(
            txn("Salary", 3000.00, 30, type = TransactionType.INCOME),
            txn("Salary", 3000.00, 0, type = TransactionType.INCOME)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).isEmpty()
    }

    @Test
    fun detect_sortsByDetectedCountDescending() {
        val transactions = listOf(
            txn("Spotify", 9.99, 60),
            txn("Spotify", 9.99, 30),
            txn("Spotify", 9.99, 0),
            txn("Netflix", 15.99, 30),
            txn("Netflix", 15.99, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(2)
        assertThat(result[0].name).isEqualTo("spotify")
        assertThat(result[0].detectedFromCount).isEqualTo(3)
        assertThat(result[1].name).isEqualTo("netflix")
        assertThat(result[1].detectedFromCount).isEqualTo(2)
    }

    @Test
    fun detect_computesNextDueDateCorrectly() {
        val transactions = listOf(
            txn("Netflix", 15.99, 30),
            txn("Netflix", 15.99, 0)
        )
        val result = RecurringBillDetector.detect(transactions)
        assertThat(result).hasSize(1)
        val bill = result[0]
        val now = System.currentTimeMillis()
        val expectedNext = now + TimeUnit.DAYS.toMillis(30)
        // Allow small tolerance for test execution time
        assertThat(bill.nextDueDate).isWithin(2000).of(expectedNext)
    }
}