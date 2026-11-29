package com.lifepad.app.domain.finance

import com.google.common.truth.Truth.assertThat
import com.lifepad.app.data.local.dao.BudgetWithSpendingRaw
import com.lifepad.app.data.local.entity.GoalEntity
import com.lifepad.app.data.local.entity.GoalType
import com.lifepad.app.data.local.entity.RecurringBillEntity
import com.lifepad.app.data.local.entity.TransactionType
import org.junit.Test
import java.util.concurrent.TimeUnit

class InsightGeneratorTest {

    private fun budget(
        categoryName: String,
        limitAmount: Double,
        spent: Double
    ): BudgetWithSpendingRaw {
        // BudgetWithSpendingRaw has: id, categoryId, limitAmount, period, categoryName, spent
        return BudgetWithSpendingRaw(
            id = 1,
            categoryId = 1,
            limitAmount = limitAmount,
            period = "MONTHLY",
            categoryName = categoryName,
            spent = spent
        )
    }

    private fun goal(
        name: String,
        targetAmount: Double,
        currentAmount: Double
    ): GoalEntity {
        return GoalEntity(
            id = 1,
            name = name,
            type = GoalType.SAVINGS,
            targetAmount = targetAmount,
            currentAmount = currentAmount,
            monthlyContribution = 0.0,
            deadline = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365),
            accountId = 1L,
            notes = "",
            isCompleted = false,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun bill(
        name: String,
        amount: Double,
        daysFromNow: Int
    ): RecurringBillEntity {
        val now = System.currentTimeMillis()
        return RecurringBillEntity(
            id = 1,
            name = name,
            amount = amount,
            frequency = com.lifepad.app.data.local.entity.BillFrequency.MONTHLY,
            nextDueDate = now + TimeUnit.DAYS.toMillis(daysFromNow.toLong()),
            categoryId = 1,
            transactionType = TransactionType.EXPENSE,
            createdAt = now,
            updatedAt = now
        )
    }

    private fun categorySpending(categoryName: String, amount: Double) =
        CategorySpendingData(categoryName, amount)

    @Test
    fun generate_budgetAlertOverBudget_createsWarningInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = listOf(categorySpending("Food", 800.0)),
            budgetsWithSpending = listOf(budget("Food", 600.0, 800.0)),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val alert = insights.find { it.type == InsightType.BUDGET_ALERT && it.severity == InsightSeverity.WARNING }
        assertThat(alert).isNotNull()
        assertThat(alert!!.title).contains("Over Budget: Food")
        assertThat(alert.body).contains("exceeded")
    }

    @Test
    fun generate_budgetAlertAt85Percent_createsWarningInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = listOf(categorySpending("Transport", 425.0)),
            budgetsWithSpending = listOf(budget("Transport", 500.0, 425.0)), // 85%
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val alert = insights.find { it.type == InsightType.BUDGET_ALERT && it.severity == InsightSeverity.WARNING }
        assertThat(alert).isNotNull()
        assertThat(alert!!.title).contains("Budget Alert: Transport")
    }

    @Test
    fun generate_budgetUnder85Percent_noAlert() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = listOf(categorySpending("Entertainment", 200.0)),
            budgetsWithSpending = listOf(budget("Entertainment", 500.0, 200.0)), // 40%
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val alert = insights.find { it.type == InsightType.BUDGET_ALERT }
        assertThat(alert).isNull()
    }

    @Test
    fun generate_billDueSoon_createsWarningInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = listOf(bill("Rent", 1500.0, 3)),
            activeGoals = emptyList()
        )
        val billInsight = insights.find { it.type == InsightType.BILL_DUE_SOON }
        assertThat(billInsight).isNotNull()
        assertThat(billInsight!!.title).isEqualTo("Bill Due: Rent")
        assertThat(billInsight.body).contains("in 3 days")
    }

    @Test
    fun generate_billDueToday_usesTodayLabel() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = listOf(bill("Subscription", 15.99, 0)),
            activeGoals = emptyList()
        )
        val billInsight = insights.find { it.type == InsightType.BILL_DUE_SOON }
        assertThat(billInsight).isNotNull()
        assertThat(billInsight!!.body).contains("today")
    }

    @Test
    fun generate_billDueTomorrow_usesTomorrowLabel() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = listOf(bill("Subscription", 15.99, 1)),
            activeGoals = emptyList()
        )
        val billInsight = insights.find { it.type == InsightType.BILL_DUE_SOON }
        assertThat(billInsight).isNotNull()
        assertThat(billInsight!!.body).contains("tomorrow")
    }

    @Test
    fun generate_billBeyond7Days_noInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = listOf(bill("Annual Fee", 100.0, 10)),
            activeGoals = emptyList()
        )
        val billInsight = insights.find { it.type == InsightType.BILL_DUE_SOON }
        assertThat(billInsight).isNull()
    }

    @Test
    fun generate_spendingUpOver10Percent_createsWarningInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3300.0, // 17.8% increase from 2800
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val trend = insights.find { it.type == InsightType.SPENDING_TREND }
        assertThat(trend).isNotNull()
        assertThat(trend!!.severity).isEqualTo(InsightSeverity.WARNING)
        assertThat(trend.title).isEqualTo("Spending Up")
    }

    @Test
    fun generate_spendingDownOver10Percent_createsPositiveInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 2400.0, // 14.3% decrease from 2800
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val trend = insights.find { it.type == InsightType.SPENDING_TREND }
        assertThat(trend).isNotNull()
        assertThat(trend!!.severity).isEqualTo(InsightSeverity.POSITIVE)
        assertThat(trend.title).isEqualTo("Spending Down")
    }

    @Test
    fun generate_spendingChangeUnder10Percent_noTrendInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 2900.0, // 3.6% increase
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val trend = insights.find { it.type == InsightType.SPENDING_TREND }
        assertThat(trend).isNull()
    }

    @Test
    fun generate_topCategory_createsInfoInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = listOf(
                categorySpending("Food", 800.0),
                categorySpending("Transport", 300.0)
            ),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val top = insights.find { it.type == InsightType.TOP_CATEGORY }
        assertThat(top).isNotNull()
        assertThat(top!!.title).isEqualTo("Top Category")
        assertThat(top.body).contains("Food")
        assertThat(top.body).contains("800")
    }

    @Test
    fun generate_savingsAchieved_createsPositiveInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val savings = insights.find { it.type == InsightType.SAVINGS_ACHIEVED }
        assertThat(savings).isNotNull()
        assertThat(savings!!.severity).isEqualTo(InsightSeverity.POSITIVE)
        assertThat(savings.body).contains("2,000")
    }

    @Test
    fun generate_noSavings_noSavingsInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 3000.0,
            thisMonthExpenses = 3500.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = emptyList()
        )
        val savings = insights.find { it.type == InsightType.SAVINGS_ACHIEVED }
        assertThat(savings).isNull()
    }

    @Test
    fun generate_goalProgress90Percent_createsPositiveInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = listOf(goal("Emergency Fund", 10000.0, 9500.0)) // 95%
        )
        val goalInsight = insights.find { it.type == InsightType.GOAL_PROGRESS }
        assertThat(goalInsight).isNotNull()
        assertThat(goalInsight!!.severity).isEqualTo(InsightSeverity.POSITIVE)
        assertThat(goalInsight.title).contains("Almost There")
    }

    @Test
    fun generate_goalProgress50Percent_createsInfoInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = listOf(goal("Vacation", 2000.0, 1000.0)) // 50%
        )
        val goalInsight = insights.find { it.type == InsightType.GOAL_PROGRESS }
        assertThat(goalInsight).isNotNull()
        assertThat(goalInsight!!.severity).isEqualTo(InsightSeverity.INFO)
        assertThat(goalInsight.title).contains("Halfway")
    }

    @Test
    fun generate_goalProgressUnder50Percent_noInsight() {
        val insights = InsightGenerator.generate(
            thisMonthIncome = 5000.0,
            thisMonthExpenses = 3000.0,
            lastMonthIncome = 5000.0,
            lastMonthExpenses = 2800.0,
            categorySpending = emptyList(),
            budgetsWithSpending = emptyList(),
            upcomingBills = emptyList(),
            activeGoals = listOf(goal("House Down Payment", 50000.0, 10000.0)) // 20%
        )
        val goalInsight = insights.find { it.type == InsightType.GOAL_PROGRESS }
        assertThat(goalInsight).isNull()
    }
}