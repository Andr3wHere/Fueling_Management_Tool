
package cz.ddt.fuelingmanagementtool.feature.fuel_record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.ddt.fuelingmanagementtool.data.local.dao.FuelRecordDao
import cz.ddt.fuelingmanagementtool.data.local.entity.FuelRecordEntity
import cz.ddt.fuelingmanagementtool.data.repository.FuelRecordRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject


@HiltViewModel
class FuelRecordViewModel @Inject constructor(
    private val fuelRecordDao: FuelRecordDao,
    private val fuelRecordRepository: FuelRecordRepository
) : ViewModel() {

    val records = fuelRecordDao.getAllRecords()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _isSaving = MutableStateFlow(false)
    val isSaving = _isSaving.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError = _saveError.asStateFlow()

    private val _saveSuccessful = MutableStateFlow(false)
    val saveSuccessful = _saveSuccessful.asStateFlow()

    private val _isDeleting = MutableStateFlow(false)
    val isDeleting = _isDeleting.asStateFlow()

    private val _deleteSuccessful = MutableStateFlow(false)
    val deleteSuccessful = _deleteSuccessful.asStateFlow()

    private val recordsBeingDeleted = mutableSetOf<Long>()

    suspend fun getRecordById(id: Long): FuelRecordEntity? {
        return fuelRecordRepository.getRecordById(id)
    }
    fun saveRecord(
        date: String,
        liters: String,
        price: String,
        unitPrice: String,
        vehicleId: Long,
        originalRecord: FuelRecordEntity? = null,
        isFullTank: Boolean = originalRecord?.isFullTank ?: false,
        odometerKm: String = originalRecord?.odometerKm?.toString().orEmpty()
    ) {
        if (_isSaving.value || _isDeleting.value) return

        _saveError.value = null
        _saveSuccessful.value = false

        val parsedDate = try {
            LocalDate.parse(date.trim())
        } catch (e: Exception) {
            _saveError.value = "Neplatné datum. Použij RRRR-MM-DD."
            return
        }

        val validation = validateFuelRecordForm(
            liters = liters,
            totalPrice = price,
            unitPrice = unitPrice,
            odometer = odometerKm
        )

        val volume = when (val result = validation.liters) {
            is FuelNumericValidationResult.Valid -> result.scaledValue
            is FuelNumericValidationResult.Invalid -> {
                _saveError.value = result.error.toSaveErrorMessage(FuelRecordField.LITERS)
                return
            }
        }

        val totalPrice = when (val result = validation.totalPrice) {
            is FuelNumericValidationResult.Valid -> result.scaledValue
            is FuelNumericValidationResult.Invalid -> {
                _saveError.value = result.error.toSaveErrorMessage(FuelRecordField.TOTAL_PRICE)
                return
            }
        }

        val unitPriceValue = when (val result = validation.unitPrice) {
            is FuelNumericValidationResult.Valid -> result.scaledValue
            is FuelNumericValidationResult.Invalid -> {
                _saveError.value = result.error.toSaveErrorMessage(FuelRecordField.UNIT_PRICE)
                return
            }
        }

        val parsedOdometerKm = when (val result = validation.odometer) {
            is OdometerValidationResult.Valid -> result.value
            is OdometerValidationResult.Invalid -> {
                _saveError.value = result.error.toSaveErrorMessage()
                return
            }
        }

        _isSaving.value = true

        viewModelScope.launch {
            try {
                if (originalRecord == null) {
                    fuelRecordDao.insertRecord(
                        FuelRecordEntity(
                            date = parsedDate,
                            volumeCentilitres = volume,
                            totalPriceHalers = totalPrice,
                            unitPriceHalersPerLitre = unitPriceValue,
                            vehicleId = vehicleId,
                            isFullTank = isFullTank,
                            odometerKm = parsedOdometerKm
                        )
                    )
                } else {
                    val updatedRecord = originalRecord.copy(
                        date = parsedDate,
                        volumeCentilitres = volume,
                        totalPriceHalers = totalPrice,
                        unitPriceHalersPerLitre = unitPriceValue,
                        isFullTank = isFullTank,
                        odometerKm = parsedOdometerKm
                    )

                    if (fuelRecordRepository.updateRecord(updatedRecord) == 0) {
                        _saveError.value = "Tankování už neexistuje."
                        return@launch
                    }
                }
                _saveSuccessful.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _saveError.value =
                    "Záznam se nepodařilo uložit: ${e.message ?: "Neznámá chyba"}"
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun clearSaveStatus() {
        _saveError.value = null
        _saveSuccessful.value = false
    }

    fun deleteRecord(record: FuelRecordEntity) {
        if (_isSaving.value || !recordsBeingDeleted.add(record.id)) return

        _isDeleting.value = true
        _deleteSuccessful.value = false
        _saveError.value = null

        viewModelScope.launch {
            try {
                fuelRecordRepository.deleteRecord(record)
                _deleteSuccessful.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _saveError.value =
                    "Záznam se nepodařilo smazat: ${e.message ?: "Neznámá chyba"}"
            } finally {
                recordsBeingDeleted.remove(record.id)
                _isDeleting.value = recordsBeingDeleted.isNotEmpty()
            }
        }
    }
}
