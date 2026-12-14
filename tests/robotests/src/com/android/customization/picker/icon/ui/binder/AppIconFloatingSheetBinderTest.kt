/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.customization.picker.icon.ui.binder

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.recyclerview.widget.RecyclerView
import androidx.test.filters.SmallTest
import com.android.customization.model.grid.FakeShapeGridManager
import com.android.customization.module.logging.TestThemesUserEventLogger
import com.android.customization.picker.icon.data.repository.FakeIconStyleRepository
import com.android.customization.picker.icon.domain.interactor.AppIconInteractor
import com.android.customization.picker.icon.shared.model.IconStyle
import com.android.customization.picker.icon.shared.model.IconStyleModel
import com.android.customization.picker.icon.ui.util.IconStyleViewUtil
import com.android.customization.picker.icon.ui.viewmodel.AppIconPickerViewModel
import com.android.customization.picker.icon.ui.viewmodel.ShapeIconViewModel
import com.android.customization.picker.mode.data.repository.DarkModeStateRepository
import com.android.themepicker.R
import com.android.wallpaper.module.InjectorProvider
import com.android.wallpaper.picker.common.icon.ui.viewmodel.Icon
import com.android.wallpaper.picker.customization.ui.viewmodel.ColorUpdateViewModel
import com.android.wallpaper.picker.option.ui.viewmodel.OptionItemViewModel2
import com.android.wallpaper.testing.TestInjector
import com.android.wallpaper.testing.collectLastValue
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.internal.lifecycle.RetainedLifecycleImpl
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@HiltAndroidTest
@OptIn(ExperimentalCoroutinesApi::class)
@SmallTest
@RunWith(RobolectricTestRunner::class)
class AppIconFloatingSheetBinderTest {

    @get:Rule var hiltRule = HiltAndroidRule(this)

    @Inject lateinit var testDispatcher: TestDispatcher
    @Inject lateinit var testScope: TestScope
    @Inject lateinit var interactor: AppIconInteractor
    @Inject lateinit var iconStyleRepository: FakeIconStyleRepository
    @Inject lateinit var shapeManager: FakeShapeGridManager
    @Inject lateinit var darkModeStateRepository: DarkModeStateRepository
    @Inject lateinit var logger: TestThemesUserEventLogger
    @Inject lateinit var testInjector: TestInjector
    @Inject @ApplicationContext lateinit var appContext: Context

    private lateinit var appIconPickerViewModel: AppIconPickerViewModel
    private lateinit var colorUpdateViewModel: ColorUpdateViewModel
    private lateinit var lifecycleOwner: TestLifecycleOwner
    private lateinit var floatingSheetView: View
    private lateinit var showAppLabelsSwitch: MaterialSwitch

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle
            get() = registry
    }

    private val noOpIconStyleViewUtil =
        object : IconStyleViewUtil {
            override fun getOnClick(iconStyle: IconStyle): (() -> Unit)? = null

            override fun bindIconOptionView(
                view: View,
                iconStyleModel: IconStyleModel,
                colorUpdateViewModel: ColorUpdateViewModel,
                shouldAnimateColor: () -> Boolean,
                lifecycleOwner: LifecycleOwner,
            ): DisposableHandle? = null

            override fun bindShapeIconPreview(
                view: View,
                iconStyleModel: IconStyleModel?,
                shapeIcon: ShapeIconViewModel?,
                colorUpdateViewModel: ColorUpdateViewModel,
                shouldAnimateColor: () -> Boolean,
                lifecycleOwner: LifecycleOwner,
            ): DisposableHandle? = null

            override fun bindIconColors(
                iconStyleModel: IconStyleModel,
                icon: Icon,
                colorUpdateViewModel: ColorUpdateViewModel,
                shouldAnimateColor: () -> Boolean,
                lifecycleOwner: LifecycleOwner,
            ): DisposableHandle? = null

            override fun getIcon(iconStyleModel: IconStyleModel?, shapePath: String?): Icon? = null

            override fun bindListDivider(
                options: List<OptionItemViewModel2<IconStyleModel>>,
                list: RecyclerView,
                optionIconHeightPx: Int?,
            ) {}
        }

    @Before
    fun setUp() {
        hiltRule.inject()
        Dispatchers.setMain(testDispatcher)
        InjectorProvider.setInjector(testInjector)

        shapeManager.setShapeOptions(FakeShapeGridManager.DEFAULT_SHAPE_OPTION_LIST)
        appIconPickerViewModel =
            AppIconPickerViewModel(appContext, interactor, logger, testScope.backgroundScope)
        colorUpdateViewModel =
            ColorUpdateViewModel(appContext, RetainedLifecycleImpl(), darkModeStateRepository)
        lifecycleOwner = TestLifecycleOwner()

        val themedContext =
            ContextThemeWrapper(appContext, com.android.wallpaper.R.style.WallpaperTheme)
        floatingSheetView =
            LayoutInflater.from(themedContext).inflate(R.layout.floating_sheet_app_icon, null)
        showAppLabelsSwitch = floatingSheetView.requireViewById(R.id.show_app_labels_switch)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun showAppLabelsSwitch_asyncInitialLoad_doesNotTriggerSpuriousOverride() =
        testScope.runTest {
            val previewing = collectLastValue(appIconPickerViewModel.previewingShouldShowAppLabels)
            val onApply = collectLastValue(appIconPickerViewModel.iconStyleAndShapeOnApply)

            val binding =
                AppIconFloatingSheetBinder.bind(
                    view = floatingSheetView,
                    viewModel = appIconPickerViewModel,
                    isFloatingSheetActive = { true },
                    iconStyleViewUtil = noOpIconStyleViewUtil,
                    colorUpdateViewModel = colorUpdateViewModel,
                    lifecycleOwner = lifecycleOwner,
                    backgroundDispatcher = testDispatcher,
                )
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()

            assertThat(showAppLabelsSwitch.isChecked).isFalse()
            assertThat(onApply()).isNull()

            // Simulate async repository load resolving true after initial false emission.
            iconStyleRepository.setShouldShowAppLabels(true)
            runCurrent()

            assertThat(previewing()).isTrue()
            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            // Verify initial false -> true sync did not silently dirty overridingShouldShowAppLabels.
            iconStyleRepository.setShouldShowAppLabels(false)
            runCurrent()
            assertThat(previewing()).isFalse()
            assertThat(showAppLabelsSwitch.isChecked).isFalse()
            assertThat(onApply()).isNull()

            iconStyleRepository.setShouldShowAppLabels(true)
            runCurrent()
            assertThat(previewing()).isTrue()
            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            // Simulate stale unchecked view state restored while stopped before re-entering STARTED.
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            runCurrent()
            showAppLabelsSwitch.isChecked = false
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()

            assertThat(previewing()).isTrue()
            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            binding.onDestroy()
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }

    @Test
    fun showAppLabelsSwitch_afterUserDisableAndDiscard_doesNotOscillateOnReenter() =
        testScope.runTest {
            iconStyleRepository.setShouldShowAppLabels(true)
            val previewing = collectLastValue(appIconPickerViewModel.previewingShouldShowAppLabels)
            val onApply = collectLastValue(appIconPickerViewModel.iconStyleAndShapeOnApply)

            val binding =
                AppIconFloatingSheetBinder.bind(
                    view = floatingSheetView,
                    viewModel = appIconPickerViewModel,
                    isFloatingSheetActive = { true },
                    iconStyleViewUtil = noOpIconStyleViewUtil,
                    colorUpdateViewModel = colorUpdateViewModel,
                    lifecycleOwner = lifecycleOwner,
                    backgroundDispatcher = testDispatcher,
                )
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()

            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            // User toggles Show app names off, then discards changes and exits sheet.
            showAppLabelsSwitch.performClick()
            runCurrent()
            assertThat(showAppLabelsSwitch.isChecked).isFalse()
            assertThat(previewing()).isFalse()
            assertThat(onApply()).isNotNull()

            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            appIconPickerViewModel.resetPreview()
            runCurrent()

            // Re-entering Icons -> Names starts with stale unchecked switch view while
            // viewModel previewingShouldShowAppLabels is true.
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()

            assertThat(previewing()).isTrue()
            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            binding.onDestroy()
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }

    @Test
    fun showAppLabelsSwitch_userClick_togglesPreviewAndApplyState() =
        testScope.runTest {
            iconStyleRepository.setShouldShowAppLabels(true)
            val previewing = collectLastValue(appIconPickerViewModel.previewingShouldShowAppLabels)
            val onApply = collectLastValue(appIconPickerViewModel.iconStyleAndShapeOnApply)

            val binding =
                AppIconFloatingSheetBinder.bind(
                    view = floatingSheetView,
                    viewModel = appIconPickerViewModel,
                    isFloatingSheetActive = { true },
                    iconStyleViewUtil = noOpIconStyleViewUtil,
                    colorUpdateViewModel = colorUpdateViewModel,
                    lifecycleOwner = lifecycleOwner,
                    backgroundDispatcher = testDispatcher,
                )
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            runCurrent()

            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(onApply()).isNull()

            showAppLabelsSwitch.performClick()
            runCurrent()
            assertThat(showAppLabelsSwitch.isChecked).isFalse()
            assertThat(previewing()).isFalse()
            assertThat(onApply()).isNotNull()

            showAppLabelsSwitch.performClick()
            runCurrent()
            assertThat(showAppLabelsSwitch.isChecked).isTrue()
            assertThat(previewing()).isTrue()
            assertThat(onApply()).isNull()

            binding.onDestroy()
            lifecycleOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
}
