package ru.diafilm.app.viewer

sealed interface ViewerInput {
    data object PreviousFrame : ViewerInput
    data object NextFrame : ViewerInput
    data object ToggleControls : ViewerInput
    data object TogglePlayback : ViewerInput
}
