# Implementation Plan - Mutual Ratings & Profile Integration for Caregivers and Representatives

This plan addresses the issue where ratings were not fully reflecting or visible for caregivers, and implements mutual rating capabilities and profile rating summaries (average rating and total reviews) for both **caregivers** and **representatives**.

## User Review Required

> [!IMPORTANT]
> - **Mutual Ratings**: Previously, only representatives could rate caregivers. This plan enables bidirectional/mutual rating so that caregivers can also rate representatives upon service completion in `HistorialScreen`.
> - **Profile Visibility**: Both caregivers and representatives will now have their `CalificacionesSection` (showing average rating, total reviews, and review list) visible on their own `ProfileScreen` and when viewed via `OtherFichaScreen`.

## Proposed Changes

### ViewModel & Services
#### [MODIFY] [SolicitudViewModel.kt](file:///C:/Users/Guillermo Flores/Documents/GitHub/cuidale-app/app/src/main/java/com/example/cuidaleapp/viewmodel/SolicitudViewModel.kt)
- Update `calificarServicio` to correctly identify whether the logged-in user is a representative rating a caregiver, or a caregiver rating a representative.
- Store the review in the target user's `fichas/{targetUid}/resenas` subcollection and update `rating_promedio` and `total_resenas` on the target user's ficha document.

### UI Screens & Components
#### [MODIFY] [HistorialScreen.kt](file:///C:/Users/Guillermo Flores/Documents/GitHub/cuidale-app/app/src/main/java/com/example/cuidaleapp/ui/screens/HistorialScreen.kt)
- Allow both representatives and caregivers to rate service history items (`HistorialCard`), enabling mutual ratings.
- Display the correct rating, review button / edit button, and observations for both roles.

#### [MODIFY] [ProfileScreen.kt](file:///C:/Users/Guillermo Flores/Documents/GitHub/cuidale-app/app/src/main/java/com/example/cuidaleapp/ui/screens/ProfileScreen.kt)
- Enable `CalificacionesSection` for both `userData.rol == "cuidador"` and `userData.rol == "representante"`, loading reviews from `fichas/{uid}/resenas` and displaying rating averages and totals.

#### [MODIFY] [OtherFichaScreen.kt](file:///C:/Users/Guillermo Flores/Documents/GitHub/cuidale-app/app/src/main/java/com/example/cuidaleapp/ui/screens/OtherFichaScreen.kt)
- Ensure that `CalificacionesSection` loads and displays ratings and reviews for any viewed profile (`cuidador` or `representante`).

## Verification Plan

### Automated Tests
- Build the project using Gradle build to ensure no compilation errors.

### Manual Verification
- Test rating a service from Representative -> Caregiver, and verify it appears in Caregiver's profile (`ProfileScreen`) and when viewed by others (`OtherFichaScreen`).
- Test rating a service from Caregiver -> Representative, and verify it appears in Representative's profile (`ProfileScreen`) and when viewed by others (`OtherFichaScreen`).
- Verify average calculation and total reviews count are correctly updated and displayed for both roles.
