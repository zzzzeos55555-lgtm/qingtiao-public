package com.qingtiao.app.presentation.home

import com.qingtiao.app.AppSnapshot

data class HomeUiState(
    val isLoading: Boolean = true,
    val snapshot: AppSnapshot? = null,
    val errorMessage: String? = null,
)
