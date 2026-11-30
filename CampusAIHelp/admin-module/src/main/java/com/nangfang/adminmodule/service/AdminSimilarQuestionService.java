package com.nangfang.adminmodule.service;

import com.nangfang.adminmodule.entity.SimilarQuestionAddForm;
import com.nangfang.adminmodule.entity.SimilarQuestionUpdateForm;

public interface AdminSimilarQuestionService {
    void addSimilar(SimilarQuestionAddForm form);

    void updateSimilar(SimilarQuestionUpdateForm form);

    void deleteSimilar(Long id);
}
