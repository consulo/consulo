/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.it.inspection;

import consulo.it.HeadlessProjectExtension;
import consulo.language.editor.impl.internal.inspection.InspectionProjectProfileManagerImpl;
import consulo.language.editor.impl.internal.inspection.scheme.InspectionProfileImpl;
import consulo.language.editor.inspection.scheme.InspectionProfile;
import consulo.language.editor.inspection.scheme.InspectionProfileManager;
import consulo.language.editor.inspection.scheme.InspectionProjectProfileManager;
import consulo.project.Project;
import consulo.util.jdom.JDOMUtil;
import org.jdom.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The files projects already have have to be read, and to stay as they are.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class InspectionProfileStorageTest {
    private static final String TWO_PROFILES = """
        <settings>
          <profile version="1.0" is_locked="true">
            <option name="myName" value="Mine" />
            <description>What we agreed on</description>
            <inspection_tool class="OfPluginWhichIsNotInstalled" enabled="false" level="ERROR" enabled_by_default="false">
              <scope name="Tests" level="WARNING" enabled="true" />
              <option name="ignored" value="a,b" />
            </inspection_tool>
          </profile>
          <profile version="1.0">
            <option name="myName" value="Project Default" />
          </profile>
          <option name="PROJECT_PROFILE" value="Mine" />
          <option name="USE_PROJECT_PROFILE" value="true" />
          <version value="1.0" />
        </settings>""";

    private InspectionProjectProfileManagerImpl myManager;
    private Element myOldState;

    @BeforeEach
    public void setUp(Project project) {
        myManager = InspectionProjectProfileManagerImpl.getInstanceImpl(project);
        myOldState = myManager.getState();
    }

    @AfterEach
    public void tearDown() {
        myManager.loadState(myOldState);
    }

    @Test
    public void stateIsWrittenAsItWasRead() throws Exception {
        myManager.loadState(JDOMUtil.load(new StringReader(TWO_PROFILES)));
        assertThat(JDOMUtil.writeElement(myManager.getState())).isEqualTo(TWO_PROFILES);
    }

    @Test
    public void profileOfProject() throws Exception {
        myManager.loadState(JDOMUtil.load(new StringReader(TWO_PROFILES)));
        InspectionProfileImpl profile = myManager.getCurrentProfile();
        assertThat(profile.getName()).isEqualTo("Mine");
        assertThat(profile.isProjectLevel()).isTrue();
        assertThat(profile.isProfileLocked()).isTrue();
        assertThat(profile.getDescription()).isEqualTo("What we agreed on");
        assertThat(profile.getProfileManager()).isSameAs(myManager);
        assertThat(myManager.getAvailableProfileNames()).containsExactlyInAnyOrder("Mine", "Project Default");
        assertThat(myManager.getProfiles()).extracting(InspectionProfile::getName).containsExactlyInAnyOrder("Mine", "Project Default");

        myManager.setProjectProfile(null);
        assertThat(myManager.getInspectionProfile()).isSameAs(InspectionProfileManager.getInstance().getRootProfile());
        assertThat(myManager.getInspectionProfile().isProjectLevel()).isFalse();
    }

    @Test
    public void copyIsIndependent(Project project) throws Exception {
        myManager.loadState(JDOMUtil.load(new StringReader(TWO_PROFILES)));
        InspectionProfileImpl profile = myManager.getCurrentProfile();
        InspectionProfileImpl copy = (InspectionProfileImpl) profile.getModifiableModel();
        copy.setName("Other");
        assertThat(profile.getName()).isEqualTo("Mine");
        assertThat(copy.getDescription()).isEqualTo("What we agreed on");
        assertThat(InspectionProjectProfileManager.getInstance(project).getCurrentProfile()).isSameAs(profile);
    }
}
