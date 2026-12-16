package com.blackice.bc1;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectCopies;
import com.blackice.bc1.editor.ProjectStore;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ProjectTemplateStoreTest {
    @Test public void templatesStayOutOfProjectsAndDeletingOneLeavesEveryCopyIntact() throws Exception {
        Context context = new WorkspaceV2Test().inst.getTargetContext();
        ProjectStore projects = new ProjectStore(context);
        ProjectStore templates = ProjectStore.templates(context);
        EditProject source = new EditProject();
        source.overlays.add(new EditProject.Overlay());
        EditProject template = ProjectCopies.fresh(source, "Title sequence");
        EditProject copy = null;
        boolean saved = false, savedTemplate = false, savedCopy = false;
        try {
            projects.save(source);
            saved = true;
            templates.save(template);
            savedTemplate = true;
            assertTrue(templates.browser().stream().anyMatch(e -> template.id.equals(e.id)));
            assertFalse(projects.browser().stream().anyMatch(e -> template.id.equals(e.id)));
            copy = ProjectCopies.fresh(templates.load(template.id), "New title");
            copy.overlays.get(0).text = "Edited";
            projects.save(copy);
            savedCopy = true;
            assertEquals("BLACK ICE", templates.load(template.id).overlays.get(0).text);
            templates.delete(template.id);
            savedTemplate = false;
            assertEquals("Edited", projects.load(copy.id).overlays.get(0).text);
            assertEquals("BLACK ICE", projects.load(source.id).overlays.get(0).text);
        } finally {
            if (savedCopy) projects.delete(copy.id);
            if (savedTemplate) templates.delete(template.id);
            if (saved) projects.delete(source.id);
        }
    }
}
