package com.bjfu.lincao.core.directory.dto;

import java.util.List;

public record AccountDirectoryOptions(List<Organization> organizations, List<Person> people) {
    public record Organization(String orgId, String orgName) {}
    public record Person(String personId, String personName, String orgId) {}
}
