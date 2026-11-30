/*
 * verinice.veo
 * Copyright (C) 2020  Jochen Kemnade.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.veo.persistence.access;

import static java.util.Collections.singleton;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.commons.collections4.ListUtils;
import org.springframework.transaction.annotation.Transactional;

import org.veo.core.UserAccessRights;
import org.veo.core.VeoConstants;
import org.veo.core.entity.CustomLink;
import org.veo.core.entity.Domain;
import org.veo.core.entity.Element;
import org.veo.core.entity.Scope;
import org.veo.core.entity.Unit;
import org.veo.core.entity.exception.NotFoundException;
import org.veo.core.repository.ElementRepository;
import org.veo.core.repository.PagingConfiguration;
import org.veo.persistence.access.jpa.CustomLinkDataRepository;
import org.veo.persistence.access.jpa.ElementDataRepository;
import org.veo.persistence.access.jpa.InspectionFindingDataRepository;
import org.veo.persistence.access.jpa.ScopeDataRepository;
import org.veo.persistence.access.query.ElementQueryFactory;
import org.veo.persistence.entity.jpa.ElementData;
import org.veo.persistence.entity.jpa.ScopeData;
import org.veo.persistence.entity.jpa.ValidationService;

@Transactional(readOnly = true)
abstract class AbstractElementRepository<T extends Element, S extends ElementData>
    extends AbstractIdentifiableVersionedRepository<T, S> implements ElementRepository<T> {

  protected final ElementDataRepository<S> dataRepository;
  private final CustomLinkDataRepository linkDataRepository;

  final ScopeDataRepository scopeDataRepository;
  protected final ElementQueryFactory elementQueryFactory;
  private final InspectionFindingDataRepository inspectionFindingDataRepository;
  final Class<T> elementType;

  AbstractElementRepository(
      ElementDataRepository<S> dataRepository,
      ValidationService validation,
      CustomLinkDataRepository linkDataRepository,
      ScopeDataRepository scopeDataRepository,
      ElementQueryFactory elementQueryFactory,
      InspectionFindingDataRepository inspectionFindingDataRepository,
      Class<T> elementType) {
    super(dataRepository, validation);
    this.dataRepository = dataRepository;
    this.linkDataRepository = linkDataRepository;
    this.scopeDataRepository = scopeDataRepository;
    this.elementQueryFactory = elementQueryFactory;
    this.inspectionFindingDataRepository = inspectionFindingDataRepository;
    this.elementType = elementType;
  }

  @Override
  public Set<T> findByDomain(Domain domain) {
    var query = query(domain.getOwningClient().get());
    query.whereDomainsContain(domain);
    return new HashSet<>(query.execute(PagingConfiguration.UNPAGED).resultPage());
  }

  @Override
  public Set<T> findByUnit(Unit owner) {
    var query = query(owner.getClient());
    query.whereOwnerIs(owner);
    query.fetchAppliedCatalogItems();
    query.fetchParentsAndChildrenAndSiblings();
    query.fetchRisks();
    query.fetchRiskValuesAspects();
    return new HashSet<>(query.execute(PagingConfiguration.UNPAGED).resultPage());
  }

  @Transactional
  @Override
  public void deleteAll(Set<T> elements) {
    Set<UUID> elementIds = elements.stream().map(Element::getId).collect(Collectors.toSet());
    ListUtils.partition(List.copyOf(elementIds), VeoConstants.DB_QUERY_CHUNK_SIZE)
        .forEach(inspectionFindingDataRepository::deleteAllByElementIdIn);
    deleteLinksByTargets(elementIds);

    elements.forEach(e -> e.getLinks().clear());
    elements.forEach(Element::remove);

    dataRepository.deleteAllById(elementIds);
  }

  @Override
  public Optional<T> findById(UUID id, UserAccessRights user) {
    return dataRepository
        .findById(id, user.getClientId(), user.isUnitAccessRestricted(), user.getReadableUnitIds())
        .map(e -> (T) e);
  }

  @Override
  public T getById(UUID id, UserAccessRights user) {
    return findById(id, user).orElseThrow(() -> new NotFoundException(id, elementType));
  }

  @Override
  public T getByIdWithLinkTargets(UUID id, UserAccessRights user) {
    return dataRepository
        .findByIdWithLinkTargets(
            id, user.getClientId(), user.isUnitAccessRestricted(), user.getReadableUnitIds())
        .map(e -> (T) e)
        .orElseThrow(() -> new NotFoundException(id, elementType));
  }

  @Override
  public Set<T> findByIds(Set<UUID> ids, UserAccessRights user) {
    return dataRepository
        .findByIds(
            ids, user.getClientId(), user.isUnitAccessRestricted(), user.getReadableUnitIds())
        .stream()
        .map(e -> (T) e)
        .collect(Collectors.toSet());
  }

  @Override
  @Transactional
  public void deleteById(UUID id) {
    inspectionFindingDataRepository.deleteAllByElementIdIn(singleton(id));
    deleteLinksByTargets(Set.of(id));

    // remove element from scope members:
    Set<Scope> scopes = scopeDataRepository.findDistinctOthersByMemberIds(singleton(id));
    scopes.stream().map(ScopeData.class::cast).forEach(scopeData -> scopeData.removeMemberById(id));

    dataRepository.deleteById(id);
  }

  private void deleteLinksByTargets(Set<UUID> targetElementIds) {
    // using deleteAll() to utilize batching and optimistic locking:
    var links = linkDataRepository.findLinksFromOtherElementsByTargetIds(targetElementIds);
    linkDataRepository.deleteAll(links);
    links.forEach(CustomLink::remove);
  }

  @Override
  public T getByIdWithParents(UUID elementId, UserAccessRights userAccessRights) {
    return dataRepository
        .findByIdWithParents(
            elementId,
            userAccessRights.getClientId(),
            userAccessRights.isUnitAccessRestricted(),
            userAccessRights.getReadableUnitIds())
        .map(e -> (T) e)
        .orElseThrow(() -> new NotFoundException(elementId, elementType));
  }
}
