package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.dto.ExamSubmitDTO;
import com.xingguang.delivery.entity.ExamQuestion;
import com.xingguang.delivery.entity.ExamRecord;
import com.xingguang.delivery.mapper.ExamQuestionMapper;
import com.xingguang.delivery.mapper.ExamRecordMapper;
import com.xingguang.delivery.vo.ExamRecordVO;
import com.xingguang.delivery.vo.ExamQuestionVO;
import com.xingguang.delivery.vo.ExamResultItemVO;
import com.xingguang.delivery.vo.ExamResultVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** 外卖考试：题库查询、自动评分、成绩记录。 */
@Service
public class ExamService {

    private final ExamQuestionMapper questionMapper;
    private final ExamRecordMapper recordMapper;
    private final ObjectMapper json = new ObjectMapper();

    public ExamService(ExamQuestionMapper questionMapper, ExamRecordMapper recordMapper) {
        this.questionMapper = questionMapper;
        this.recordMapper = recordMapper;
    }

    /** 前端答题用题目：绝不返回答案与解析。 */
    public List<ExamQuestionVO> questions() {
        return enabledQuestions().stream().map(this::toQuestionVO).collect(Collectors.toList());
    }

    /** 提交并自动评分；一个用户只允许提交一次。未答题目按 0 分处理。 */
    public ExamResultVO submit(long userId, ExamSubmitDTO body) {
        ExamRecord existing = latestRecord(userId);
        if (existing != null) {
            throw new BizException(10001, "考试已提交，不能重复提交");
        }

        List<ExamQuestion> questions = enabledQuestions();
        if (questions.isEmpty()) {
            throw new BizException(10001, "考试题目未配置");
        }

        Map<String, String> submitted = normalizeAnswers(body == null ? null : body.getAnswers());
        int correct = 0;
        int unanswered = 0;
        int score = 0;
        List<ExamResultItemVO> items = new ArrayList<>();

        for (ExamQuestion q : questions) {
            String userAnswer = submitted.get(String.valueOf(q.getId()));
            if (userAnswer == null || userAnswer.isBlank()) unanswered++;
            boolean right = userAnswer != null && userAnswer.equalsIgnoreCase(q.getAnswer());
            int gained = right && q.getScore() != null ? q.getScore() : 0;
            if (right) correct++;
            score += gained;

            ExamResultItemVO item = new ExamResultItemVO();
            item.setQuestionId(q.getId());
            item.setStem(q.getStem());
            item.setUserAnswer(userAnswer);
            item.setCorrectAnswer(q.getAnswer());
            item.setCorrect(right);
            item.setExplanation(q.getExplanation());
            item.setScore(q.getScore());
            item.setGainedScore(gained);
            items.add(item);
        }

        ExamRecord record = new ExamRecord();
        record.setUserId(userId);
        record.setAnswersJson(writeJson(submitted));
        record.setScore(score);
        record.setCorrectCount(correct);
        record.setTotalCount(questions.size());
        record.setUnansweredCount(unanswered);
        record.setSubmittedAt(LocalDateTime.now());
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            throw new BizException(10001, "考试已提交，不能重复提交");
        }

        ExamResultVO result = new ExamResultVO();
        result.setRecordId(record.getId());
        result.setScore(score);
        result.setFullScore(fullScore(questions));
        result.setCorrectCount(correct);
        result.setTotalCount(questions.size());
        result.setUnansweredCount(unanswered);
        result.setSubmittedAt(record.getSubmittedAt());
        result.setItems(items);
        return result;
    }

    /** 最近一次成绩详情。 */
    public ExamResultVO result(long userId) {
        ExamRecord record = latestRecord(userId);
        return record == null ? null : buildResult(record, enabledQuestions());
    }

    /** 成绩列表摘要。 */
    public List<ExamRecordVO> records(long userId) {
        List<ExamRecord> records = recordMapper.selectList(Wrappers.<ExamRecord>lambdaQuery()
                .eq(ExamRecord::getUserId, userId)
                .orderByDesc(ExamRecord::getSubmittedAt));
        int full = fullScore(enabledQuestions());
        return records.stream().map(r -> {
            ExamRecordVO vo = new ExamRecordVO();
            vo.setId(r.getId());
            vo.setScore(r.getScore());
            vo.setFullScore(full);
            vo.setCorrectCount(r.getCorrectCount());
            vo.setTotalCount(r.getTotalCount());
            vo.setUnansweredCount(r.getUnansweredCount());
            vo.setSubmittedAt(r.getSubmittedAt());
            return vo;
        }).collect(Collectors.toList());
    }

    private List<ExamQuestion> enabledQuestions() {
        return questionMapper.selectList(Wrappers.<ExamQuestion>lambdaQuery()
                .eq(ExamQuestion::getEnabled, 1)
                .orderByAsc(ExamQuestion::getSortNo));
    }

    private ExamRecord latestRecord(long userId) {
        LambdaQueryWrapper<ExamRecord> q = Wrappers.<ExamRecord>lambdaQuery()
                .eq(ExamRecord::getUserId, userId)
                .orderByDesc(ExamRecord::getSubmittedAt);
        return recordMapper.selectOne(q);
    }

    private ExamQuestionVO toQuestionVO(ExamQuestion q) {
        ExamQuestionVO vo = new ExamQuestionVO();
        vo.setId(q.getId());
        vo.setType(q.getType());
        vo.setStem(q.getStem());
        vo.setOptions(parseOptions(q.getOptionsJson()));
        vo.setScore(q.getScore());
        return vo;
    }

    private ExamResultVO buildResult(ExamRecord record, List<ExamQuestion> questions) {
        Map<String, String> submitted = parseAnswers(record.getAnswersJson());
        List<ExamResultItemVO> items = new ArrayList<>();
        for (ExamQuestion q : questions) {
            String userAnswer = submitted.get(String.valueOf(q.getId()));
            boolean right = userAnswer != null && userAnswer.equalsIgnoreCase(q.getAnswer());
            int gained = right && q.getScore() != null ? q.getScore() : 0;

            ExamResultItemVO item = new ExamResultItemVO();
            item.setQuestionId(q.getId());
            item.setStem(q.getStem());
            item.setUserAnswer(userAnswer);
            item.setCorrectAnswer(q.getAnswer());
            item.setCorrect(right);
            item.setExplanation(q.getExplanation());
            item.setScore(q.getScore());
            item.setGainedScore(gained);
            items.add(item);
        }

        ExamResultVO vo = new ExamResultVO();
        vo.setRecordId(record.getId());
        vo.setScore(record.getScore());
        vo.setFullScore(fullScore(questions));
        vo.setCorrectCount(record.getCorrectCount());
        vo.setTotalCount(record.getTotalCount());
        vo.setUnansweredCount(record.getUnansweredCount());
        vo.setSubmittedAt(record.getSubmittedAt());
        vo.setItems(items);
        return vo;
    }

    private Map<String, String> normalizeAnswers(List<ExamSubmitDTO.Answer> answers) {
        if (answers == null || answers.isEmpty()) return new LinkedHashMap<>();
        Map<String, String> map = new LinkedHashMap<>();
        for (ExamSubmitDTO.Answer a : answers) {
            if (a == null || a.getQuestionId() == null || a.getOptionKey() == null) continue;
            String key = a.getOptionKey().trim().toUpperCase(Locale.ROOT);
            if (!key.isBlank()) map.put(String.valueOf(a.getQuestionId()), key);
        }
        return map;
    }

    private int fullScore(List<ExamQuestion> questions) {
        return questions.stream()
                .filter(q -> q.getScore() != null)
                .mapToInt(ExamQuestion::getScore)
                .sum();
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, String>> parseOptions(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
        try {
            return json.readValue(raw, new TypeReference<List<Map<String, String>>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Map<String, String> parseAnswers(String raw) {
        if (raw == null || raw.isBlank()) return Collections.emptyMap();
        try {
            return json.readValue(raw, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }
}
