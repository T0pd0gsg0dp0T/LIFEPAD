package com.lifepad.app.domain.finance

import com.google.common.truth.Truth.assertThat
import com.lifepad.app.data.local.entity.BillFrequency
import com.lifepad.app.data.local.entity.RecurringBillEntity
import com.lifepad.app.data.local.entity.TransactionType
import org.junit.Test
import java.util.Calendar
import java.util.concurrent.TimeUnit

class CashflowForecasterTest {

    private fun bill(
        id: Long,
        amount: Double,
        daysFromNow: Int,
        frequency: BillFrequency = BillFrequency.MONTHLY,
        type: TransactionType = TransactionType.EXPENSE
    ): RecurringBillEntity {
        val now = System.currentTimeMillis()
        return RecurringBillEntity(
            id = id,
            name = "Bill $id",
            amount = amount,
            frequency = frequency,
            nextDueDate = now + TimeUnit.DAYS.toMillis(daysFromNow.toLong()),
            categoryId = 1,
            transactionType = type,
            createdAt = now,
            updatedAt = now
        )
    }

    @Test
    fun forecast_returnsCorrectNumberOfPoints() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = emptyList(),
            forecastDays = 30
        )
        assertThat(points).hasSize(31) // 0 to 30 inclusive
    }

    @Test
    fun forecast_startsWithCurrentBalance() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = emptyList(),
            forecastDays = 7
        )
        assertThat(points[0].balance).isEqualTo(1000.0)
        assertThat(points[0].dayIndex).isEqualTo(0)
    }

    @Test
    fun forecast_appliesExpenseBillOnDueDate() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 100.0, 3)), // due on day 3
            forecastDays = 7
        )
        assertThat(points[2].balance).isEqualTo(1000.0) // day 2, not yet applied
        assertThat(points[3].balance).isEqualTo(900.0)  // day 3, bill applied
        assertThat(points[4].balance).isEqualTo(900.0)  // day 4, stays
    }

    @Test
    fun forecast_appliesIncomeBillAsPositive() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 500.0, 2, type = TransactionType.INCOME)),
            forecastDays = 5
        )
        assertThat(points[1].balance).isEqualTo(1000.0)
        assertThat(points[2].balance).isEqualTo(1500.0)
        assertThat(points[3].balance).isEqualTo(1500.0)
    }

    @Test
    fun forecast_handlesWeeklyBillMultipleOccurrences() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 50.0, 2, frequency = BillFrequency.WEEKLY)),
            forecastDays = 20
        )
        // Day 2, 9, 16 should have deductions
        assertThat(points[1].balance).isEqualTo(1000.0)
        assertThat(points[2].balance).isEqualTo(950.0)
        assertThat(points[8].balance).isEqualTo(950.0)
        assertThat(points[9].balance).isEqualTo(900.0)
        assertThat(points[15].balance).isEqualTo(900.0)
        assertThat(points[16].balance).isEqualTo(850.0)
    }

    @Test
    fun forecast_handlesBiweeklyBill() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 100.0, 5, frequency = BillFrequency.BIWEEKLY)),
            forecastDays = 30
        )
        // Day 5, 19
        assertThat(points[4].balance).isEqualTo(1000.0)
        assertThat(points[5].balance).isEqualTo(900.0)
        assertThat(points[18].balance).isEqualTo(900.0)
        assertThat(points[19].balance).isEqualTo(800.0)
    }

    @Test
    fun forecast_multipleBillsSameDay_summed() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(
                bill(1, 100.0, 3),
                bill(2, 50.0, 3)
            ),
            forecastDays = 5
        )
        assertThat(points[3].balance).isEqualTo(850.0)
    }

    @Test
    fun forecast_billsOutsideWindow_notApplied() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 100.0, 50)), // beyond 30-day window
            forecastDays = 30
        )
        assertThat(points.last().balance).isEqualTo(1000.0)
    }

    @Test
    fun forecast_roundsToTwoDecimals() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = listOf(bill(1, 33.333, 1)),
            forecastDays = 2
        )
        assertThat(points[1].balance).isEqualTo(966.67)
    }

    @Test
    fun forecast_forecastDaysZero_returnsSinglePoint() {
        val points = CashflowForecaster.forecast(
            currentBalance = 1000.0,
            confirmedBills = emptyList(),
            forecastDays = 0
        )
        assertThat(points).hasSize(1)
        assertThat(points[0].balance).isEqualTo(1000.0)
    }
}